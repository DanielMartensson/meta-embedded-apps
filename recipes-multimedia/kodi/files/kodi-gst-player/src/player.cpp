#include "player.h"
#include "ytdlp.h"

#include <QRunnable>

#include <QFile>
#include <QGuiApplication>
#include <QDir>
#include <QHash>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QDateTime>
#include <QEventLoop>
#include <QPointer>
#include <QRegularExpression>
#include <QSet>
#include <QStandardPaths>
#include <QThread>
#include <QTimer>
#include <QUrl>
#include <QVariant>
#include <QVariantMap>
#include <QWindow>

#include <algorithm>
#include <cstdio>

#include <gst/app/gstappsrc.h>

#include <sys/stat.h>
#include <unistd.h>

#include <gst/gst.h>
#include <gst/video/videooverlay.h>

#if defined(YTGST_WAYLAND_EMBED)
// The GStreamer Wayland library is unstable API by declaration - but it is
// exactly what waylandsink uses internally, and the display-handle context it
// provides is the supported way to hand a sink an existing connection.
#define GST_USE_UNSTABLE_API

#include <gst/wayland/wayland.h>

// The picture's window is a Qt Quick window, so the sink has to render into a
// sub-surface of a surface Qt owns. Both the window's wl_surface and the Wayland
// connection behind it come from Qt's Wayland platform plugin, which only
// exposes them through these private headers.
#include <QtWaylandClient/private/qwaylanddisplay_p.h>
#include <QtWaylandClient/private/qwaylandwindow_p.h>
#endif

// Short code -> display name for the most common subtitle languages.
static QString languageName(const QString &code)
{
    static const QHash<QString, QString> names{
        {QStringLiteral("en"), QStringLiteral("English")},
        {QStringLiteral("sv"), QStringLiteral("Svenska")},
        {QStringLiteral("de"), QStringLiteral("Deutsch")},
        {QStringLiteral("fr"), QStringLiteral("Français")},
        {QStringLiteral("es"), QStringLiteral("Español")},
        {QStringLiteral("it"), QStringLiteral("Italiano")},
        {QStringLiteral("pt"), QStringLiteral("Português")},
        {QStringLiteral("nl"), QStringLiteral("Nederlands")},
        {QStringLiteral("pl"), QStringLiteral("Polski")},
        {QStringLiteral("ru"), QStringLiteral("Русский")},
        {QStringLiteral("ja"), QStringLiteral("日本語")},
        {QStringLiteral("ko"), QStringLiteral("한국어")},
        {QStringLiteral("zh"), QStringLiteral("中文")},
        {QStringLiteral("ar"), QStringLiteral("العربية")},
        {QStringLiteral("tr"), QStringLiteral("Türkçe")},
        {QStringLiteral("fi"), QStringLiteral("Suomi")},
        {QStringLiteral("no"), QStringLiteral("Norsk")},
        {QStringLiteral("da"), QStringLiteral("Dansk")},
    };
    // "en-US" / "en-orig" -> "en"
    const QString base = code.section(QLatin1Char('-'), 0, 0).toLower();
    const auto it = names.constFind(base);
    if (it != names.constEnd())
        return it.value();
    return code;
}

static QString stripVttTags(QString text)
{
    static const QRegularExpression tag(QStringLiteral("<[^>]*>"));
    text.remove(tag);
    text.replace(QLatin1String("&amp;"), QLatin1String("&"));
    text.replace(QLatin1String("&lt;"), QLatin1String("<"));
    text.replace(QLatin1String("&gt;"), QLatin1String(">"));
    text.replace(QLatin1String("&quot;"), QLatin1String("\""));
    text.replace(QLatin1String("&#39;"), QLatin1String("'"));
    text.replace(QLatin1String("&nbsp;"), QLatin1String(" "));
    return text.trimmed();
}

static bool parseVttTimestamp(const QString &value, qint64 *ms)
{
    // Supports "HH:MM:SS.mmm" and "MM:SS.mmm".
    const QStringList parts = value.trimmed().split(QLatin1Char(':'));
    if (parts.size() < 2 || parts.size() > 3)
        return false;
    bool ok = false;
    double seconds = parts.last().toDouble(&ok);
    if (!ok)
        return false;
    const int minutes = parts.at(parts.size() - 2).toInt(&ok);
    if (!ok)
        return false;
    const int hours = parts.size() == 3 ? parts.at(0).toInt(&ok) : 0;
    if (!ok)
        return false;
    *ms = static_cast<qint64>(((hours * 60 + minutes) * 60 + seconds) * 1000.0);
    return true;
}

// The STM32MP25 VPU only has stateless H.264 and VP8 decoders (v4l2slh264dec,
// v4l2slvp8dec), while YouTube serves VP9/AV1 by default - and libav's software
// VP9 decoder is far too slow for the two Cortex-A35 cores. On that target the
// video therefore has to be pinned to H.264, or yt-dlp hands over a stream that
// is either unplayable or runs at a few frames per second. Everywhere else (no
// v4l2slh264dec in the registry at all) keep yt-dlp's own choice, so VP9/AV1
// still play - decoded in software or on the GPU.
static bool preferH264()
{
    static const bool onlyH264 = []() -> bool {
        gst_init(nullptr, nullptr); // idempotent; the registry needs it
        if (!gst_element_factory_find("v4l2slh264dec"))
            return false;
        return !gst_element_factory_find("v4l2slvp9dec")
            && !gst_element_factory_find("v4l2slav1dec");
    }();
    return onlyH264;
}

// Builds the yt-dlp format string. height <= 0 means the best available stream.
//
// HLS/m3u8 comes first and DASH/mp4 (protocol "https") second. Measured on the
// target: qtdemux refuses to seek in YouTube's fragmented DASH mp4 (the seek
// returns false and the position just keeps running), while the HLS video
// stream seeks exactly - and "gst-discoverer" reports "Seekable: yes" for both,
// so only an actual seek tells them apart. yt-dlp names the protocols
// "m3u8_native" and "https" (older releases: "m3u8"/"mp4"), so match the
// prefixes - matching the wrong name means the first alternative silently never
// applies. Where the hardware only has H.264/VP8 decoders the codec is pinned as
// well, see preferH264() above.
//
// The panel is 60 Hz and the seat's films are measured at 57-60 fps, so a
// variant at 50 fps or more is asked for first: on a film that has one, that is
// the 1080p60 stream (for aqz-KE-bpKQ yt-dlp names it "312+234", 1080, 60.0);
// on a film that has none, the `fps` filter fails and the same HLS/DASH
// alternatives without it follow.
static QString formatForHeight(int height)
{
    const QString codec = preferH264() ? QStringLiteral("[vcodec^=avc1]") : QString();
    const QString hls = QStringLiteral("[protocol^=m3u8]");
    const QString dash = QStringLiteral("[protocol^=https]");
    const QString smooth = QStringLiteral("[fps>=50]");
    if (height > 0) {
        return QStringLiteral("bestvideo[height<=%1]%2%3%5+bestaudio%3"
                              "/bestvideo[height<=%1]%2%4%5+bestaudio%4"
                              "/bestvideo[height<=%1]%2%3+bestaudio%3"
                              "/bestvideo[height<=%1]%2%4+bestaudio%4"
                              "/bestvideo[height<=%1]%2+bestaudio"
                              "/best[height<=%1]%2")
            .arg(height)
            .arg(codec)
            .arg(hls)
            .arg(dash)
            .arg(smooth);
    }
    return QStringLiteral("bestvideo%1%2%5+bestaudio%2"
                          "/bestvideo%1%3%5+bestaudio%3"
                          "/bestvideo%1%2+bestaudio%2"
                          "/bestvideo%1%3+bestaudio%3"
                          "/bestvideo%1+bestaudio/best%1")
        .arg(codec)
        .arg(hls)
        .arg(dash)
        .arg(smooth);
}

// Picks an installed browser to fetch YouTube cookies from.
static QString browserForCookies()
{
    const QString home = QDir::homePath();
    static const struct { const char *name; const char *dir; } browsers[] = {
        {"firefox", "/.mozilla/firefox"},
        {"chromium", "/.config/chromium"},
        {"chrome", "/.config/google-chrome"},
        {"brave", "/.config/BraveSoftware/Brave-Browser"},
        {"edge", "/.config/microsoft-edge"},
        {"vivaldi", "/.config/vivaldi"},
        {"opera", "/.config/opera"},
    };
    for (const auto &browser : browsers) {
        if (QDir(home + QLatin1String(browser.dir)).exists())
            return QString::fromLatin1(browser.name);
    }
    return QString();
}

// Temporary cookie jar that yt-dlp writes to; read immediately afterwards and removed.
static QString cookieFilePath()
{
    return QDir::tempPath() + QStringLiteral("/ytgst-cookies.txt");
}

// HLS fragments end in zero-payload TS padding packets. They advance the
// continuity counter, but tsdemux only sees packets with payload, so the next
// fragment's first packet - the PUSI that starts its IDR frame - looks like a
// continuity mismatch and is dropped, smearing the picture until the next
// fragment. GStreamer 1.30 lets an HLS pipeline turn the counter check off;
// the layer's 1.28.5 backport adds the same property. Guarded so an older
// GStreamer still builds and runs.
static void relaxTsdemuxContinuity(GstElement *element)
{
    if (element
        && g_object_class_find_property(G_OBJECT_GET_CLASS(element),
                                        "ignore-continuity-counter"))
        g_object_set(element, "ignore-continuity-counter", TRUE, nullptr);
}

// decodebin creates the audio demuxer itself, so catch its tsdemux as it lands.
static void onDecodebinDeepElementAdded(GstBin *, GstBin *, GstElement *element,
                                        gpointer)
{
    relaxTsdemuxContinuity(element);
}

// Links a pad that a demuxer only exposes once the stream arrives to the next
// element in the chain.
//
// gst_parse_bin_from_description() completes this "delayed link" by itself when
// it parses a whole pipeline, but not when the chain ends up in a bin:
// hlsdemux, tsdemux and qtdemux create their pads at runtime, the parser gives
// up with "Delayed linking failed" and no frame ever reaches the sink. The
// video chain is therefore built from single elements in buildPipeline() and
// its dynamic pads are linked here.
static void linkDemuxPadTo(GstPad *pad, GstElement *element)
{
    if (GST_PAD_DIRECTION(pad) != GST_PAD_SRC)
        return;
    GstPad *sink = gst_element_get_static_pad(element, "sink");
    if (!sink)
        return;
    if (!gst_pad_is_linked(sink))
        gst_pad_link(pad, sink);
    gst_object_unref(sink);
}

// hlsdemux announces its stream pad after the playlist has been read.
static void onHlsdemuxPadAdded(GstElement *, GstPad *pad, gpointer userData)
{
    linkDemuxPadTo(pad, GST_ELEMENT(userData));
}

// tsdemux (MPEG-TS) and qtdemux (mp4) expose one pad per elementary stream.
// Only the H.264 video stream continues to h264parse; anything else (an audio
// track of the same container, for example) is left alone.
static void onDemuxPadAdded(GstElement *, GstPad *pad, gpointer userData)
{
    if (GST_PAD_DIRECTION(pad) != GST_PAD_SRC)
        return;
    GstCaps *caps = gst_pad_get_current_caps(pad);
    if (!caps)
        caps = gst_pad_query_caps(pad, nullptr);
    bool video = false;
    if (caps && gst_caps_get_size(caps) > 0) {
        const gchar *name = gst_structure_get_name(gst_caps_get_structure(caps, 0));
        video = g_str_has_prefix(name, "video/");
    }
    if (caps)
        gst_caps_unref(caps);
    if (video)
        linkDemuxPadTo(pad, GST_ELEMENT(userData));
}

// decodebin exposes one pad per stream it decoded. In the audio branch that is
// the audio, which continues into audioconvert.
static void onDecodebinPadAdded(GstElement *, GstPad *pad, gpointer userData)
{
    if (GST_PAD_DIRECTION(pad) != GST_PAD_SRC)
        return;
    linkDemuxPadTo(pad, GST_ELEMENT(userData));
}

// A file that is already on the disk has its sound in the same container as
// its picture, so one qtdemux hands out both pads. This callback is attached
// to the same demuxer as onDemuxPadAdded() (which takes the video pad for the
// decoder) and takes the audio pad for the audio chain of the same bin. The
// pair, not one callback, keeps the two streams apart.
static void onAudioPadAdded(GstElement *, GstPad *pad, gpointer userData)
{
    if (GST_PAD_DIRECTION(pad) != GST_PAD_SRC)
        return;
    GstCaps *caps = gst_pad_get_current_caps(pad);
    if (!caps)
        caps = gst_pad_query_caps(pad, nullptr);
    bool audio = false;
    if (caps && gst_caps_get_size(caps) > 0) {
        const gchar *name = gst_structure_get_name(gst_caps_get_structure(caps, 0));
        audio = g_str_has_prefix(name, "audio/");
    }
    if (caps)
        gst_caps_unref(caps);
    if (audio)
        linkDemuxPadTo(pad, GST_ELEMENT(userData));
}

// gst_bin_get_by_name() only looks at direct children; the video sink chain is
// a bin of its own, so its elements have to be searched recursively.
Player::Player(QObject *parent)
    : QObject(parent)
{
    m_urlFetch.setProcessChannelMode(QProcess::SeparateChannels);

    // YTGST_HEIGHT=<n> starts playback at that height instead of the 480p
    // default. The resolution menu in the window overrides it; this is meant
    // for measuring and for scripted playback, where no menu can be clicked.
    const QByteArray startHeight = qgetenv("YTGST_HEIGHT");
    if (!startHeight.isEmpty()) {
        bool ok = false;
        const int height = startHeight.toInt(&ok);
        if (ok && height >= 0)
            m_requestedHeight = height;
    }

    m_tick = new QTimer(this);
    m_tick->setInterval(250);
    connect(m_tick, &QTimer::timeout, this, &Player::updateProgress);

    connect(&m_urlFetch, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished),
            this, [this](int exitCode, QProcess::ExitStatus exitStatus) {
        if (exitStatus != QProcess::NormalExit || exitCode != 0) {
            m_loading = false;
            emit loadingChanged();
            const QByteArray err = m_urlFetch.readAllStandardError().trimmed();
            const QString detail = QString::fromUtf8(err).left(300);
            emit errorOccurred(detail.isEmpty()
                                   ? QStringLiteral("yt-dlp could not fetch the stream")
                                   : QStringLiteral("yt-dlp: %1").arg(detail));
            return;
        }
        handleFetchOutput();
    });

    m_net = new QNetworkAccessManager(this);

    m_download.setProcessChannelMode(QProcess::SeparateChannels);
    connect(&m_download, &QProcess::readyReadStandardOutput, this, &Player::readDownloadOutput);
    connect(&m_download, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this,
            [this](int exitCode, QProcess::ExitStatus exitStatus) {
        if (!m_downloading)
            return;
        m_downloading = false;
        emit downloadingChanged();

        if (m_downloadCancelled) {
            m_downloadCancelled = false;
            m_downloadProgress = 0.0;
            emit downloadProgressChanged();
            setDownloadStatus(QString());
            return;
        }

        if (exitStatus == QProcess::NormalExit && exitCode == 0) {
            m_downloadProgress = 1.0;
            emit downloadProgressChanged();
            setDownloadStatus(tr("Download complete"));
        } else {
            const QByteArray err = m_download.readAllStandardError().trimmed();
            setDownloadStatus(err.isEmpty()
                                  ? tr("Download failed")
                                  : tr("Error: %1").arg(QString::fromUtf8(err).right(160)));
        }
        QTimer::singleShot(10000, this, [this]() {
            if (!m_downloading)
                setDownloadStatus(QString());
        });
    });
}

Player::~Player()
{
    disposePipeline();
    if (m_download.state() != QProcess::NotRunning) {
        m_download.kill();
        m_download.waitForFinished(2000);
    }
}

void Player::setDownloadStatus(const QString &status)
{
    if (m_downloadStatus == status)
        return;
    m_downloadStatus = status;
    emit downloadStatusChanged();
}

void Player::download()
{
    if (m_watchUrl.isEmpty())
        return;

    if (m_downloading) {
        m_downloadCancelled = true;
        m_download.kill();
        return;
    }

    const QString executable = ytDlpExecutable();
    if (executable.isEmpty()) {
        setDownloadStatus(tr("yt-dlp not found"));
        return;
    }

    QString dir = QStandardPaths::writableLocation(QStandardPaths::DownloadLocation);
    if (dir.isEmpty())
        dir = QStandardPaths::writableLocation(QStandardPaths::MoviesLocation);
    if (dir.isEmpty())
        dir = QDir::homePath();
    QDir().mkpath(dir);

    m_downloadCancelled = false;
    m_downloading = true;
    emit downloadingChanged();
    m_downloadProgress = 0.0;
    emit downloadProgressChanged();
    setDownloadStatus(tr("Downloading..."));

    // The download follows the resolution the panel is set to, and prefers
    // H.264 + AAC: those two merge into a plain .mp4 that every player opens,
    // while VP9/Opus or AV1 in MP4 is a gamble. The fallbacks keep the download
    // working when a video only exists as VP9/Opus, and the remux makes sure
    // the file ends up with an .mp4 extension even when no merge was needed.
    QString format;
    if (m_resolution > 0) {
        format = QStringLiteral("bv*[vcodec^=avc1][height<=%1]+ba[ext=m4a]/"
                                "bv*[ext=mp4][height<=%1]+ba[ext=m4a]/"
                                "b[ext=mp4][height<=%1]/"
                                "bv*[height<=%1]+ba/b[height<=%1]")
                     .arg(m_resolution);
    } else {
        format = QStringLiteral("bv*[vcodec^=avc1]+ba[ext=m4a]/"
                                "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b");
    }

    const QStringList arguments{
        QStringLiteral("--newline"),
        QStringLiteral("--no-warnings"),
        QStringLiteral("--no-playlist"),
        QStringLiteral("-P"), dir,
        QStringLiteral("-o"), QStringLiteral("%(title)s [%(id)s].%(ext)s"),
        QStringLiteral("-f"), format,
        QStringLiteral("--merge-output-format"), QStringLiteral("mp4"),
        QStringLiteral("--remux-video"), QStringLiteral("mp4"),
        m_watchUrl,
    };
    m_download.start(executable, arguments);
}

void Player::readDownloadOutput()
{
    const QString text = QString::fromUtf8(m_download.readAllStandardOutput());

    // yt-dlp's output can still arrive after it has exited, and after the
    // final status ("Download complete") has been set. A finished download
    // must not be dragged back to a percentage it printed on its way out.
    if (m_download.state() == QProcess::NotRunning)
        return;

    static const QRegularExpression percent(QStringLiteral("(\\d+(?:\\.\\d+)?)%"));
    auto matches = percent.globalMatch(text);
    double latest = m_downloadProgress;
    bool found = false;
    while (matches.hasNext()) {
        latest = matches.next().captured(1).toDouble() / 100.0;
        found = true;
    }
    if (!found)
        return;

    latest = qBound(0.0, latest, 1.0);
    if (!qFuzzyCompare(latest, m_downloadProgress)) {
        m_downloadProgress = latest;
        emit downloadProgressChanged();
    }
    // Both streams are down at 100%; what yt-dlp does next is merge them into
    // the container, which can take a while for a long video. Saying so is
    // better than sitting at "Downloading... 100%".
    if (latest >= 1.0 || text.contains(QStringLiteral("Merging formats")))
        setDownloadStatus(tr("Finishing the download..."));
    else
        setDownloadStatus(tr("Downloading... %1%").arg(qRound(latest * 100.0)));
}

void Player::setTitle(const QString &title)
{
    if (m_title == title)
        return;
    m_title = title;
    emit titleChanged();
}


// === CMAF (fragmented MP4) HLS ===
//
// The seat's GStreamer 1.22.12 has no fMP4 demuxer: fmp4demux and mp4demux are
// not part of this release's isomp4 module at all (the module's source list
// has qtdemux and gstqtmux only), hlsdemux2 and dashdemux2 refuse a plain
// pipeline ("Element requires a streams-aware context"), and the classic
// dashdemux hands the raw fragments on as video/quicktime, which h264parse
// cannot take ("caps: video/quicktime ... were not compatible with:
// video/x-h264", measured). qtdemux does read them: measured on the board with
// SVT 1's own init and segments, h264 1920x1080 at 50 fps.
//
// So this class reads the media playlist itself, fetches EXT-X-MAP once, then
// the fragments in playlist order, and pushes them into an appsrc in TIME
// format. In time format qtdemux does not use a fragment's tfdt - an absolute
// media time, and the SVT 1 stream's is hours, which a sink would wait for -
// and stamps the buffers with the running time pushed here instead.

static QByteArray fetchPlaylistText(QNetworkAccessManager *net, const QUrl &url,
                                    int timeoutMs)
{
    QNetworkRequest request(url);
    request.setHeader(QNetworkRequest::UserAgentHeader,
                      QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) "
                                     "AppleWebKit/537.36 (KHTML, like Gecko) "
                                     "Chrome/126.0 Safari/537.36"));
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute,
                         QNetworkRequest::NoLessSafeRedirectPolicy);
    QNetworkReply *reply = net->get(request);
    QEventLoop loop;
    QTimer timer;
    timer.setSingleShot(true);
    QObject::connect(reply, &QNetworkReply::finished, &loop, &QEventLoop::quit);
    QObject::connect(&timer, &QTimer::timeout, &loop, &QEventLoop::quit);
    timer.start(timeoutMs);
    loop.exec();
    QByteArray body;
    if (reply->isFinished() && reply->error() == QNetworkReply::NoError)
        body = reply->readAll();
    else
        qWarning("kodi-gst-player: playlist %s: %s",
                 url.toString().toUtf8().constData(),
                 reply->errorString().toUtf8().constData());
    reply->deleteLater();
    return body;
}


// Big-endian readers/writers for the MP4 box fields rewritten below.
static quint64 readBe(const char *p, int n)
{
    quint64 v = 0;
    for (int i = 0; i < n; ++i)
        v = (v << 8) | quint8(p[i]);
    return v;
}

static void writeBe(char *p, int n, quint64 v)
{
    for (int i = n - 1; i >= 0; --i) {
        p[i] = char(v & 0xff);
        v >>= 8;
    }
}

// A CMAF fragment carries its position in the live stream in the tfdt box
// (baseMediaDecodeTime, inside moof/traf). SVT 1's value is ~54 days, and
// qtdemux uses it for the output timestamps, so a sink would wait that long:
// measured, the pipeline said "length of the film: 4684992000 ms" and the
// video sink got no frame. Subtracting the first fragment's value makes the
// timeline start at 0 and advance by one segment per fragment.
static void rebaseTfdt(QByteArray &bytes, quint64 &base, bool &haveBase)
{
    char *data = bytes.data();
    const qint64 size = bytes.size();
    qint64 pos = 0;
    while (pos + 8 <= size) {
        const quint64 boxSize = readBe(data + pos, 4);
        qint64 next = pos + qint64(boxSize);
        if (boxSize == 0)
            next = size;
        else if (boxSize == 1 && pos + 16 <= size)
            next = pos + qint64(readBe(data + pos + 8, 8));
        if (next <= pos)
            break;
        if (memcmp(data + pos + 4, "moof", 4) == 0) {
            qint64 inner = pos + 8;
            while (inner + 8 <= next) {
                const quint64 innerSize = readBe(data + inner, 4);
                if (memcmp(data + inner + 4, "traf", 4) == 0) {
                    qint64 t = inner + 8;
                    while (t + 8 <= inner + qint64(innerSize)) {
                        const quint64 childSize = readBe(data + t, 4);
                        if (childSize < 8)
                            break;
                        if (memcmp(data + t + 4, "tfdt", 4) == 0 && t + 12 <= size) {
                            const quint8 version = quint8(data[t + 8]);
                            const int width = version == 1 ? 8 : 4;
                            if (t + 12 + width <= size) {
                                char *value = data + t + 12;
                                quint64 v = readBe(value, width);
                                if (!haveBase) {
                                    base = v;
                                    haveBase = true;
                                }
                                v = v >= base ? v - base : 0;
                                writeBe(value, width, v);
                            }
                        }
                        t += qint64(childSize);
                    }
                }
                if (innerSize < 8)
                    break;
                inner += qint64(innerSize);
            }
        }
        pos = next;
    }
}


class CmafFeeder;

// Holds the first media segment of every rendition until all of them are
// ready, so the sound and the picture start on the same wall clock. Measured
// without this: the audio segments are much smaller, their first one was
// pushed 211 ms before the video's, and the sound led the picture by that much
// for the whole run (both timelines ran at exactly 100.000 % afterwards).
class CmafStartGate : public QObject
{
public:
    explicit CmafStartGate(QObject *parent = nullptr) : QObject(parent)
    {
        m_timer.setSingleShot(true);
        connect(&m_timer, &QTimer::timeout, this, [this]() { releaseAll(); });
    }

    void add(CmafFeeder *feeder)
    {
        m_feeders.append(feeder);
        ++m_expected;
    }
    void ready(CmafFeeder *feeder);
    void releaseAll();
    bool released() const { return m_released; }

private:
    QList<CmafFeeder *> m_feeders;
    QList<CmafFeeder *> m_ready;
    QTimer m_timer;
    int m_expected = 0;
    bool m_released = false;
};

class CmafFeeder : public QObject
{
public:
    CmafFeeder(QNetworkAccessManager *net, const QString &playlist,
               GstElement *appsrc, const QString &label,
               CmafStartGate *gate = nullptr, QObject *parent = nullptr)
        : QObject(parent), m_net(net), m_playlist(QUrl(playlist)),
          m_appsrc(appsrc), m_label(label), m_gate(gate)
    {
        gst_object_ref(m_appsrc);
        m_timer.setSingleShot(true);
        connect(&m_timer, &QTimer::timeout, this, &CmafFeeder::fetchPlaylist);
    }

    ~CmafFeeder() override
    {
        m_timer.stop();
        if (m_reply)
            m_reply->abort();
        gst_object_unref(m_appsrc);
    }

    void start()
    {
        // Time format: qtdemux then ignores each fragment's tfdt (an absolute
        // media time that a sink would wait for) and uses the running time
        // pushed below.
        g_object_set(m_appsrc,
                     "format", GST_FORMAT_TIME,
                     "is-live", TRUE,
                     "do-timestamp", FALSE,
                     "max-bytes", guint64(16) * 1024 * 1024,
                     "block", FALSE,
                     nullptr);
        qInfo("kodi-gst-player: %s feeder: %s", m_label.toUtf8().constData(),
              m_playlist.toString().toUtf8().constData());
        fetchPlaylist();
    }

    qint64 fedSegments() const { return m_fed; }

private:
    QNetworkRequest requestFor(const QUrl &url) const
    {
        QNetworkRequest request(url);
        request.setHeader(QNetworkRequest::UserAgentHeader,
                          QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) "
                                         "AppleWebKit/537.36 (KHTML, like Gecko) "
                                         "Chrome/126.0 Safari/537.36"));
        request.setAttribute(QNetworkRequest::RedirectPolicyAttribute,
                             QNetworkRequest::NoLessSafeRedirectPolicy);
        return request;
    }

    void schedule(int ms)
    {
        if (!m_timer.isActive())
            m_timer.start(ms);
    }

    void fetchPlaylist()
    {
        // A segment fetch uses the same busy flag. Returning here without a new
        // timer would end the playlist refresh for good - measured: the picture
        // played its first three segments and then froze at 0 fps. Ask again
        // instead; the single-shot timer is idle by now.
        if (m_busy) {
            schedule(500);
            return;
        }
        m_busy = true;
        m_reply = m_net->get(requestFor(m_playlist));
        connect(m_reply, &QNetworkReply::finished, this, [this]() {
            QNetworkReply *reply = m_reply;
            m_reply = nullptr;
            m_busy = false;
            handlePlaylist(reply);
            reply->deleteLater();
        });
    }

    void handlePlaylist(QNetworkReply *reply)
    {
        if (reply->error() != QNetworkReply::NoError) {
            if (++m_failures > 10) {
                qWarning("kodi-gst-player: %s feeder: giving up on the playlist (%s)",
                         m_label.toUtf8().constData(),
                         reply->errorString().toUtf8().constData());
                return;
            }
            schedule(2000);
            return;
        }
        m_failures = 0;
        const QString text = QString::fromUtf8(reply->readAll());
        if (!text.contains(QLatin1String("#EXTM3U"))) {
            schedule(2000);
            return;
        }

        QString initUri;
        qint64 sequence = 0;
        int targetMs = m_targetMs;
        QList<QUrl> segments;
        QList<qint64> durations;
        double pending = 0.0;
        const QRegularExpression uriRe(QStringLiteral("URI=\"([^\"]+)\""));
        const QStringList lines = text.split(QLatin1Char('\n'));
        for (const QString &raw : lines) {
            const QString line = raw.trimmed();
            if (line.startsWith(QLatin1String("#EXT-X-MEDIA-SEQUENCE:")))
                sequence = line.mid(22).toLongLong();
            else if (line.startsWith(QLatin1String("#EXT-X-TARGETDURATION:")))
                targetMs = qMax(1000, line.mid(22).toInt() * 1000);
            else if (line.startsWith(QLatin1String("#EXT-X-MAP:"))) {
                const auto match = uriRe.match(line);
                if (match.hasMatch())
                    initUri = match.captured(1);
            } else if (line.startsWith(QLatin1String("#EXTINF:"))) {
                pending = line.mid(8).section(QLatin1Char(','), 0, 0).toDouble();
            } else if (!line.isEmpty() && !line.startsWith(QLatin1Char('#'))) {
                segments.append(m_playlist.resolved(QUrl(line)));
                durations.append(qint64(pending * 1000000000.0));
                pending = 0.0;
            }
        }
        m_targetMs = targetMs;
        if (!initUri.isEmpty())
            initUri = m_playlist.resolved(QUrl(initUri)).toString();
        if (initUri != m_initUri) {
            m_initUri = initUri;
            m_init.clear();
        }

        // The live edge only: on the first playlist take the last three
        // segments (SVT 1's window is 32 s), then only what is newer than what
        // has already been fed.
        qsizetype first = 0;
        if (m_lastSequence < 0)
            first = qMax<qsizetype>(0, segments.size() - 3);
        for (qsizetype i = first; i < segments.size(); ++i) {
            const qint64 seq = sequence + i;
            if (seq <= m_lastSequence)
                continue;
            m_segments.append(segments.at(i));
            m_durations.append(durations.at(i));
        }
        if (!segments.isEmpty())
            m_lastSequence = sequence + segments.size() - 1;
        schedule(qMax(1000, m_targetMs / 2));
        fetchNext();
    }

    void fetchNext()
    {
        if (m_busy)
            return;
        if (!m_initUri.isEmpty() && m_init.isEmpty()) {
            m_busy = true;
            m_reply = m_net->get(requestFor(QUrl(m_initUri)));
            connect(m_reply, &QNetworkReply::finished, this, [this]() {
                QNetworkReply *reply = m_reply;
                m_reply = nullptr;
                m_busy = false;
                if (reply->error() == QNetworkReply::NoError) {
                    m_init = reply->readAll();
                    push(m_init, 0);
                }
                reply->deleteLater();
                fetchNext();
            });
            return;
        }
        if (m_segments.isEmpty())
            return;
        const QUrl url = m_segments.takeFirst();
        const qint64 duration = m_durations.isEmpty() ? 0 : m_durations.takeFirst();
        m_busy = true;
        m_reply = m_net->get(requestFor(url));
        connect(m_reply, &QNetworkReply::finished, this, [this, duration]() {
            QNetworkReply *reply = m_reply;
            m_reply = nullptr;
            m_busy = false;
            if (reply->error() == QNetworkReply::NoError) {
                m_failures = 0;
                push(reply->readAll(), duration);
            } else if (++m_failures > 10) {
                qWarning("kodi-gst-player: %s feeder: giving up on the segments (%s)",
                         m_label.toUtf8().constData(),
                         reply->errorString().toUtf8().constData());
                reply->deleteLater();
                return;
            }
            reply->deleteLater();
            fetchNext();
        });
    }

    void push(const QByteArray &bytes, qint64 durationNs)
    {
        if (bytes.isEmpty())
            return;
        // The first media segment is held until the other rendition has its
        // own, so both start together. The init segment (duration 0) goes
        // through at once: it carries no picture or sound.
        if (m_gate && !m_released && durationNs > 0) {
            m_held.append(qMakePair(bytes, durationNs));
            m_gate->ready(this);
            return;
        }
        pushNow(bytes, durationNs);
    }

public:
    // Called by the gate when every rendition has a first segment ready.
    void releaseHeld()
    {
        m_released = true;
        const QList<QPair<QByteArray, qint64>> held = m_held;
        m_held.clear();
        for (const auto &entry : held)
            pushNow(entry.first, entry.second);
        fetchNext();
    }

private:
    void pushNow(const QByteArray &bytes, qint64 durationNs)
    {
        if (bytes.isEmpty())
            return;
        if (durationNs > 0 && !m_firstMediaLogged) {
            m_firstMediaLogged = true;
            if (qgetenv("YTGST_DEBUG_FPS") == "1")
                qInfo("kodi-gst-player: %s first media pushed at wall %lld ms, pts %lld",
                      m_label.toUtf8().constData(),
                      static_cast<long long>(QDateTime::currentMSecsSinceEpoch()),
                      static_cast<long long>(m_pts / GST_MSECOND));
        }
        // The fragment's own media time is rebased first (see rebaseTfdt()).
        QByteArray rebased = bytes;
        rebaseTfdt(rebased, m_tfdtBase, m_haveTfdtBase);
        GstBuffer *buffer = gst_buffer_new_memdup(rebased.constData(), gsize(rebased.size()));
        if (!buffer)
            return;
        GST_BUFFER_PTS(buffer) = m_pts;
        if (durationNs > 0) {
            GST_BUFFER_DURATION(buffer) = durationNs;
            m_pts += durationNs;
        }
        if (gst_app_src_push_buffer(GST_APP_SRC(m_appsrc), buffer) != GST_FLOW_OK)
            qWarning("kodi-gst-player: %s feeder: the pipeline refused a buffer",
                     m_label.toUtf8().constData());
        ++m_fed;
    }

    QNetworkAccessManager *m_net = nullptr;
    QUrl m_playlist;
    GstElement *m_appsrc = nullptr;
    QString m_label;
    CmafStartGate *m_gate = nullptr;
    QList<QPair<QByteArray, qint64>> m_held;
    bool m_released = false;
    bool m_firstMediaLogged = false;
    QTimer m_timer;
    QPointer<QNetworkReply> m_reply;
    QString m_initUri;
    QByteArray m_init;
    QList<QUrl> m_segments;
    QList<qint64> m_durations;
    qint64 m_lastSequence = -1;
    quint64 m_tfdtBase = 0;
    bool m_haveTfdtBase = false;
    qint64 m_pts = 0;
    qint64 m_fed = 0;
    int m_targetMs = 3200;
    int m_failures = 0;
    bool m_busy = false;
};


void CmafStartGate::ready(CmafFeeder *feeder)
{
    if (!m_ready.contains(feeder))
        m_ready.append(feeder);
    if (!m_timer.isActive())
        m_timer.start(3000);
    if (m_ready.size() >= m_expected)
        releaseAll();
}

void CmafStartGate::releaseAll()
{
    if (m_released)
        return;
    m_released = true;
    m_timer.stop();
    for (CmafFeeder *feeder : m_feeders)
        feeder->releaseHeld();
}

void Player::play(const QString &videoId)
{
    if (videoId.isEmpty())
        return;

    m_videoId = videoId;
    startAt(QStringLiteral("https://www.youtube.com/watch?v=%1").arg(videoId));
}

// Resolves the film at a page address - an IPTV channel entry, or any site
// yt-dlp knows. There the address is the film's own name, so yt-dlp gets it
// unchanged, and replay uses that same name (see replayCurrent()).
void Player::playAddress(const QString &address)
{
    if (address.isEmpty())
        return;

    m_videoId = address;
    startAt(address);
}

// The resolve the two above share: whatever names the film - a watch id turned
// into its watch address, or the address of another site's page - the panel
// lets go of the old film and asks yt-dlp for the new one.
void Player::startAt(const QString &watchUrl)
{
    m_localFile = false;
    m_muxedStream = false;
    disposePipeline();

    if (!qFuzzyCompare(m_rate, 1.0)) {
        m_rate = 1.0;
        emit rateChanged();
    }

    m_watchUrl = watchUrl;
    m_pendingSeek = -1;

    if (m_subtitleReply) {
        m_subtitleReply->abort();
        m_subtitleReply->deleteLater();
        m_subtitleReply = nullptr;
    }
    m_cues.clear();
    m_activeCue = -1;
    m_cueCache.clear();
    setSubtitleText(QString());
    if (!m_subtitleTracks.isEmpty()) {
        m_subtitleTracks.clear();
        emit subtitleTracksChanged();
    }
    if (!m_subtitleLanguage.isEmpty()) {
        m_subtitleLanguage.clear();
        emit subtitleLanguageChanged();
    }

    requestUrls();
}

// The YouTube film a Kodi hand-off belongs to, or empty.
//
// The address the YouTube addon resolves is signed for the iOS client, and the
// headers that signature expects are written into the address itself
// ("/range/0-|Accept=.../User-Agent/.../X-YouTube-Client-Name/5"). Measured on
// the board: a request replaying every one of them still answers 400 Bad
// Request, so that address is shaped for inputstream.adaptive and not for a
// plain HTTP source. What it does carry is the watch page it was minted for, in
// its "/Referer/<url-encoded watch address>" part. That is the film's own name,
// and the player can fetch the film under it the way the panel always has -
// yt-dlp - and decode it through the same VPU pipeline.
static QString youtubeIdFromAddress(const QString &address)
{
    const QString decoded = QUrl::fromPercentEncoding(address.toUtf8());
    static const QRegularExpression watch(
        QStringLiteral("(?:watch\\?v=|youtu\\.be/|/(?:shorts|live|embed)/)"
                       "([A-Za-z0-9_-]{11})"));
    const QRegularExpressionMatch match = watch.match(decoded);
    if (!match.hasMatch())
        return QString();
    return match.captured(1);
}

// Tells an IPTV channel entry - the page of a broadcaster yt-dlp resolves -
// from an address that is itself the stream. A direct stream ends in a container
// name (.m3u8, .mp4, .mpd, .ts...) or is a signed manifest; a page does not,
// and a broadcaster's stream address expires (measured: the Dailymotion live
// window answers 402 s of 720p25 h264, then moves on), so a list can only
// carry the page.
static bool isSitePageAddress(const QString &address)
{
    const QUrl url(address);
    if (url.scheme() != QLatin1String("http") && url.scheme() != QLatin1String("https"))
        return false;
    static const QRegularExpression container(
        QStringLiteral("\\.(m3u8|mpd|mp4|mkv|webm|mov|m4v|ts|m2ts|mp3|m4a|aac)(\\?|$)"));
    if (container.match(url.path()).hasMatch())
        return false;
    if (url.path().contains(QStringLiteral("manifest")))
        return false;
    return true;
}

// Plays a film Kodi asks for: either one that is already on the disk, or the
// address its YouTube plugin resolved. There is no yt-dlp and no resolving
// here - the plugin did that work and handed the playable address over the same
// external-player rule. For a file the container is opened by filesrc; for a
// stream by souphttpsrc; either way one demuxer gives out the picture pad and
// the sound pad, so the two streams share a clock, a base time and a set of
// seeks by construction (see buildPipeline()).

// A remote .m3u8: fetch it once, take the rung the panel asks for and the sound
// rendition the master names, and tell CMAF from MPEG-TS by EXT-X-MAP. The
// master is a list of rungs (RESOLUTION=WxH followed by the media playlist) and
// of renditions (EXT-X-MEDIA TYPE=AUDIO); the media playlist is the one that
// says how the segments are packaged.
void Player::resolvePlaylists(const QString &address)
{
    m_cmafVideo = false;
    m_cmafAudio = false;
    m_cmafVideoPlaylist.clear();
    m_cmafAudioPlaylist.clear();

    const QUrl masterUrl(address);
    const QByteArray body = fetchPlaylistText(m_net, masterUrl, 8000);
    if (body.isEmpty())
        return;
    const QString text = QString::fromUtf8(body);

    QString mediaUrl = address;
    QString audioUrl;
    int chosenHeight = 0;
    if (text.contains(QLatin1String("#EXT-X-STREAM-INF"))) {
        const QRegularExpression resolutionRe(QStringLiteral("RESOLUTION=(\\d+)x(\\d+)"));
        const QStringList lines = text.split(QLatin1Char('\n'));
        int bestHeight = -1;
        QString bestUri;
        for (int i = 0; i < lines.size(); ++i) {
            const QString line = lines.at(i).trimmed();
            if (!line.startsWith(QLatin1String("#EXT-X-STREAM-INF")))
                continue;
            int height = 0;
            const auto match = resolutionRe.match(line);
            if (match.hasMatch())
                height = match.captured(2).toInt();
            QString uri;
            for (int j = i + 1; j < lines.size(); ++j) {
                const QString next = lines.at(j).trimmed();
                if (next.isEmpty() || next.startsWith(QLatin1Char('#')))
                    continue;
                uri = next;
                break;
            }
            if (uri.isEmpty())
                continue;
            if (height <= m_requestedHeight && height > bestHeight) {
                bestHeight = height;
                bestUri = uri;
                chosenHeight = height;
            }
        }
        if (!bestUri.isEmpty())
            mediaUrl = masterUrl.resolved(QUrl(bestUri)).toString();

        // The sound: the DEFAULT audio rendition, else the first one.
        const QRegularExpression mediaRe(QStringLiteral("#EXT-X-MEDIA:([^\\n]*)"));
        const QRegularExpression uriRe(QStringLiteral("URI=\"([^\"]+)\""));
        auto it = mediaRe.globalMatch(text);
        QString firstAudio;
        while (it.hasNext()) {
            const QString attrs = it.next().captured(1);
            if (!attrs.contains(QLatin1String("TYPE=AUDIO")))
                continue;
            const auto uriMatch = uriRe.match(attrs);
            if (!uriMatch.hasMatch())
                continue;
            const QString uri = uriMatch.captured(1);
            if (firstAudio.isEmpty())
                firstAudio = uri;
            if (attrs.contains(QLatin1String("DEFAULT=YES"))) {
                audioUrl = uri;
                break;
            }
        }
        if (audioUrl.isEmpty())
            audioUrl = firstAudio;
        if (!audioUrl.isEmpty())
            audioUrl = masterUrl.resolved(QUrl(audioUrl)).toString();
    }

    const bool mediaIsAddress = mediaUrl == address;
    const QString mediaText = mediaIsAddress
        ? text : QString::fromUtf8(fetchPlaylistText(m_net, QUrl(mediaUrl), 8000));
    if (mediaText.contains(QLatin1String("#EXT-X-MAP"))) {
        m_cmafVideo = true;
        m_cmafVideoPlaylist = mediaUrl;
        m_videoUrl = mediaUrl;
        qInfo("kodi-gst-player: playlist %s is CMAF, %dp chosen, fed to qtdemux",
              QUrl(mediaUrl).fileName().toUtf8().constData(), chosenHeight);
        if (!audioUrl.isEmpty()) {
            m_cmafAudio = true;
            m_cmafAudioPlaylist = audioUrl;
            m_audioUrl = audioUrl;
            qInfo("kodi-gst-player: sound rendition %s is fed the same way",
                  QUrl(audioUrl).fileName().toUtf8().constData());
        }
    } else if (!mediaIsAddress) {
        // An MPEG-TS rung: hand hlsdemux the exact variant, not the master, so
        // it cannot pick a smaller one.
        m_videoUrl = mediaUrl;
        m_audioUrl = mediaUrl;
    }
}

void Player::playFile(const QString &path)
{
    if (path.isEmpty())
        return;

    // Everything from here to the hand-back is a Kodi session (see
    // m_kodiSession): the end of the film closes the player.
    m_kodiSession = true;

    // Kodi drives this window, so nobody can click its resolution menu: the
    // panel's 480p default would silently cap the film, which is exactly what
    // "resolved 231 m3u8_native 480p 30 fps" measured. A Kodi film asks for
    // the seat's own panel rung instead, 1080p60; YTGST_HEIGHT still wins.
    if (qgetenv("YTGST_HEIGHT").isEmpty())
        m_requestedHeight = 1080;

    // An address signed for inputstream.adaptive names its film in the watch
    // page it was minted for; that name is what the player can fetch.
    const QString youtubeId = youtubeIdFromAddress(path);
    if (!youtubeId.isEmpty()) {
        qInfo("kodi-gst-player: the address names youtube film %s, resolving it",
              youtubeId.toUtf8().constData());
        play(youtubeId);
        return;
    }

    // An IPTV channel entry names its broadcaster's page, not the stream behind
    // it; yt-dlp knows the site, so the film is resolved and decoded on the VPU.
    if (isSitePageAddress(path)) {
        qInfo("kodi-gst-player: the address names the %s site page, resolving it",
              QUrl(path).host().toUtf8().constData());
        playAddress(path);
        return;
    }

    m_videoId = path;
    disposePipeline();

    if (!qFuzzyCompare(m_rate, 1.0)) {
        m_rate = 1.0;
        emit rateChanged();
    }

    m_watchUrl = path;
    m_pendingSeek = -1;

    if (m_subtitleReply) {
        m_subtitleReply->abort();
        m_subtitleReply->deleteLater();
        m_subtitleReply = nullptr;
    }
    m_cues.clear();
    m_activeCue = -1;
    m_cueCache.clear();
    setSubtitleText(QString());
    if (!m_subtitleTracks.isEmpty()) {
        m_subtitleTracks.clear();
        emit subtitleTracksChanged();
    }
    if (!m_subtitleLanguage.isEmpty()) {
        m_subtitleLanguage.clear();
        emit subtitleLanguageChanged();
    }

    // Two shapes of the one argument. A path on the disk: filesrc, and the
    // container's own demuxer (qtdemux for an mp4) hands out both pads. An
    // address: souphttpsrc, and for YouTube the MPEG-TS segments of an HLS
    // variant carry both pads as they arrive from tsdemux.
    const QUrl streamUrl(path);
    const bool remote = streamUrl.isValid()
        && (streamUrl.scheme() == QLatin1String("http")
            || streamUrl.scheme() == QLatin1String("https"));
    m_localFile = !remote;
    m_muxedStream = remote;
    m_videoUrl = path;
    // The sound is in the same container: the audio chain reads its pad from the
    // picture's own demuxer, and this value only says "there is a sound".
    m_audioUrl = path;
    if (remote) {
        // hlsdemux unwraps a playlist, and a plain mp4 over HTTP goes to qtdemux;
        // these are the two names yt-dlp gives its own formats, see
        // formatForHeight(), and the same prefixes are matched there.
        const QString address = path.toLower();
        const bool playlist = address.contains(QLatin1String("m3u8"))
            || address.contains(QLatin1String("hls"));
        m_videoProtocol = playlist ? QStringLiteral("m3u8_native")
                                   : QStringLiteral("https");
        m_audioProtocol = m_videoProtocol;
        qInfo("kodi-gst-player: a stream from %s, read as %s",
              streamUrl.host().toUtf8().constData(),
              m_videoProtocol.toUtf8().constData());
        // A playlist is read here first: the rung and the sound rendition are
        // chosen by name, and EXT-X-MAP tells the CMAF packaging from MPEG-TS.
        if (playlist)
            resolvePlaylists(path);
    } else {
        m_videoProtocol.clear();
        m_audioProtocol.clear();
    }
    m_resolutions.clear();
    emit resolutionsChanged();
    m_resolution = 0;
    emit resolutionChanged();

    buildPipeline();
}

void Player::requestUrls()
{
    const QString executable = ytDlpExecutable();
    if (executable.isEmpty()) {
        m_loading = false;
        emit loadingChanged();
        emit errorOccurred(QStringLiteral("yt-dlp not found"));
        return;
    }

    m_loading = true;
    emit loadingChanged();

    QStringList arguments{
        QStringLiteral("-f"), formatForHeight(m_requestedHeight),
        QStringLiteral("-j"), QStringLiteral("--no-warnings"),
    };
    // Cookies are required for automatic/translated subtitles (otherwise HTTP 429).
    const QString browser = browserForCookies();
    if (!browser.isEmpty()) {
        arguments << QStringLiteral("--cookies-from-browser") << browser
                  << QStringLiteral("--cookies") << cookieFilePath();
    }
    arguments << m_watchUrl;
    m_urlFetch.start(executable, arguments);
}

void Player::readCookiesFromFile()
{
    m_cookieHeader.clear();
    const QString path = cookieFilePath();
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return;

    QStringList pairs;
    while (!file.atEnd()) {
        const QByteArray line = file.readLine().trimmed();
        if (line.isEmpty() || line.startsWith('#'))
            continue;
        const QList<QByteArray> parts = line.split('\t');
        if (parts.size() < 7)
            continue;
        const QString domain = QString::fromUtf8(parts.at(0));
        if (!domain.endsWith(QLatin1String("youtube.com"))
            && !domain.endsWith(QLatin1String("google.com")))
            continue;
        pairs.append(QStringLiteral("%1=%2")
                         .arg(QString::fromUtf8(parts.at(5)), QString::fromUtf8(parts.at(6))));
    }
    file.close();
    QFile::remove(path);
    m_cookieHeader = pairs.join(QStringLiteral("; ")).toUtf8();
}

void Player::setResolution(int height)
{
    if (height == m_requestedHeight && !m_videoUrl.isEmpty())
        return;
    if (m_watchUrl.isEmpty())
        return;

    m_requestedHeight = height;
    // Keep the position across the pipeline rebuild.
    m_pendingSeek = m_position > 0 ? m_position : 0;
    disposePipeline();
    requestUrls();
}

void Player::setSubtitleLanguage(const QString &language)
{
    if (language == m_subtitleLanguage)
        return;

    m_subtitleLanguage = language;
    emit subtitleLanguageChanged();

    if (m_subtitleReply) {
        m_subtitleReply->abort();
        m_subtitleReply->deleteLater();
        m_subtitleReply = nullptr;
    }
    m_subtitleRetries = 0;

    m_cues.clear();
    m_activeCue = -1;
    setSubtitleText(QString());

    if (language.isEmpty() || m_watchUrl.isEmpty())
        return;

    // Already fetched? Use the cache (avoids unnecessary calls and 429 throttling).
    const auto cached = m_cueCache.constFind(language);
    if (cached != m_cueCache.constEnd()) {
        m_cues = cached.value();
        updateSubtitleCue();
        return;
    }

    m_subtitleUrl.clear();
    m_subtitleAuto = false;
    for (const QVariant &entry : m_subtitleTracks) {
        const QVariantMap track = entry.toMap();
        if (track.value(QStringLiteral("code")).toString() != language)
            continue;
        m_subtitleUrl = track.value(QStringLiteral("json3")).toString();
        if (m_subtitleUrl.isEmpty())
            m_subtitleUrl = track.value(QStringLiteral("vtt")).toString();
        m_subtitleAuto = track.value(QStringLiteral("auto")).toBool();
        break;
    }
    if (m_subtitleUrl.isEmpty())
        return;

    fetchSubtitle();
}

void Player::fetchSubtitle()
{
    if (m_subtitleUrl.isEmpty())
        return;

    if (m_subtitleReply) {
        m_subtitleReply->abort();
        m_subtitleReply->deleteLater();
        m_subtitleReply = nullptr;
    }

    QNetworkRequest request{QUrl(m_subtitleUrl)};
    request.setHeader(QNetworkRequest::UserAgentHeader,
                      QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                                     "(KHTML, like Gecko) Chrome/126.0 Safari/537.36"));
    request.setRawHeader("Referer", "https://www.youtube.com/");
    request.setRawHeader("Origin", "https://www.youtube.com");
    if (!m_cookieHeader.isEmpty()
        && QUrl(m_subtitleUrl).host().endsWith(QLatin1String("youtube.com")))
        request.setRawHeader("Cookie", m_cookieHeader);
    m_subtitleReply = m_net->get(request);
    QNetworkReply *reply = m_subtitleReply;
    const QString language = m_subtitleLanguage;
    const bool autoCaptions = m_subtitleAuto;
    connect(reply, &QNetworkReply::finished, this, [this, reply, language, autoCaptions]() {
        if (m_subtitleReply != reply) {
            reply->deleteLater();
            return;
        }
        m_subtitleReply = nullptr;
        const QByteArray data = reply->readAll();
        const bool ok = reply->error() == QNetworkReply::NoError;
        reply->deleteLater();

        if (language != m_subtitleLanguage)
            return;

        if (ok && !data.isEmpty()) {
            handleSubtitleData(data, autoCaptions);
            if (!m_cues.isEmpty()) {
                m_cueCache.insert(language, m_cues);
                return;
            }
        }

        // Temporary 429/throttling – retry with increasing delay.
        if (m_subtitleRetries < 3) {
            ++m_subtitleRetries;
            const int delay = 1200 * m_subtitleRetries;
            QTimer::singleShot(delay, this, [this, language]() {
                if (language == m_subtitleLanguage && !m_subtitleReply)
                    fetchSubtitle();
            });
            return;
        }

        setSubtitleText(tr("Subtitle could not be fetched"));
    });
}

void Player::handleSubtitleData(const QByteArray &data, bool autoCaptions)
{
    if (data.trimmed().startsWith('{'))
        parseJsonSubtitles(data, autoCaptions);
    else
        parseVttSubtitles(QString::fromUtf8(data));
    updateSubtitleCue();
}

void Player::parseJsonSubtitles(const QByteArray &data, bool autoCaptions)
{
    m_cues.clear();
    m_activeCue = -1;

    const QJsonArray events =
        QJsonDocument::fromJson(data).object().value(QStringLiteral("events")).toArray();

    if (!autoCaptions) {
        for (const QJsonValue &value : events) {
            const QJsonObject event = value.toObject();
            const qint64 start = static_cast<qint64>(event.value(QStringLiteral("tStartMs")).toDouble());
            const qint64 duration = static_cast<qint64>(event.value(QStringLiteral("dDurationMs")).toDouble());
            QStringList parts;
            for (const QJsonValue &seg : event.value(QStringLiteral("segs")).toArray())
                parts.append(seg.toObject().value(QStringLiteral("utf8")).toString());
            QString text = parts.join(QString()).trimmed();
            if (text.isEmpty())
                continue;
            text.replace(QLatin1Char('\n'), QLatin1Char(' '));
            SubtitleCue cue;
            cue.start = start;
            cue.end = start + duration;
            cue.text = text;
            m_cues.append(cue);
        }
        return;
    }

    // Automatic captions: an event containing only "\n" ends the line.
    QString pending;
    qint64 pendingStart = -1;
    const auto flush = [&](qint64 end) {
        if (pendingStart >= 0 && !pending.trimmed().isEmpty()) {
            SubtitleCue cue;
            cue.start = pendingStart;
            cue.end = end > pendingStart ? end : pendingStart + 2000;
            cue.text = pending.trimmed();
            m_cues.append(cue);
        }
        pending.clear();
        pendingStart = -1;
    };
    for (const QJsonValue &value : events) {
        const QJsonObject event = value.toObject();
        const qint64 start = static_cast<qint64>(event.value(QStringLiteral("tStartMs")).toDouble());
        QStringList parts;
        for (const QJsonValue &seg : event.value(QStringLiteral("segs")).toArray())
            parts.append(seg.toObject().value(QStringLiteral("utf8")).toString());
        const QString text = parts.join(QString());
        if (text.trimmed().isEmpty()) {
            flush(start);
            continue;
        }
        if (pendingStart < 0)
            pendingStart = start;
        pending += text;
        if (pending.size() > 120)
            flush(start);
    }
    flush(m_duration > 0 ? m_duration : 0);

    std::sort(m_cues.begin(), m_cues.end(), [](const SubtitleCue &a, const SubtitleCue &b) {
        return a.start < b.start;
    });
}

void Player::parseVttSubtitles(const QString &data)
{
    m_cues.clear();
    m_activeCue = -1;

    QString text = data;
    text.replace(QLatin1String("\r\n"), QLatin1String("\n"));
    text.replace(QLatin1Char('\r'), QLatin1Char('\n'));

    const QStringList blocks = text.split(QStringLiteral("\n\n"), Qt::SkipEmptyParts);
    for (const QString &block : blocks) {
        const QStringList lines = block.split(QLatin1Char('\n'));
        int timingLine = -1;
        for (int i = 0; i < lines.size(); ++i) {
            if (lines.at(i).contains(QLatin1String("-->"))) {
                timingLine = i;
                break;
            }
        }
        if (timingLine < 0)
            continue;

        const QStringList timing = lines.at(timingLine).split(QLatin1String("-->"));
        if (timing.size() != 2)
            continue;

        SubtitleCue cue;
        if (!parseVttTimestamp(timing.at(0).trimmed(), &cue.start))
            continue;
        if (!parseVttTimestamp(timing.at(1).trimmed().section(QLatin1Char(' '), 0, 0), &cue.end))
            continue;

        QStringList cueLines;
        for (int i = timingLine + 1; i < lines.size(); ++i) {
            const QString cleaned = stripVttTags(lines.at(i));
            if (!cleaned.isEmpty())
                cueLines.append(cleaned);
        }
        if (cueLines.isEmpty())
            continue;
        cue.text = cueLines.join(QLatin1Char('\n'));

        // Skip blocks that end entirely before the previous cue (autocaption rolling).
        if (!m_cues.isEmpty() && cue.end <= m_cues.last().start)
            continue;
        m_cues.append(cue);
    }

    std::sort(m_cues.begin(), m_cues.end(), [](const SubtitleCue &a, const SubtitleCue &b) {
        return a.start < b.start;
    });
}

void Player::updateSubtitleCue()
{
    QString text;
    if (!m_subtitleLanguage.isEmpty() && !m_cues.isEmpty()) {
        if (m_activeCue >= 0 && m_activeCue < m_cues.size()
            && m_position >= m_cues.at(m_activeCue).start
            && m_position < m_cues.at(m_activeCue).end) {
            text = m_cues.at(m_activeCue).text;
        } else {
            for (int i = 0; i < m_cues.size(); ++i) {
                if (m_position >= m_cues.at(i).start && m_position < m_cues.at(i).end) {
                    m_activeCue = i;
                    text = m_cues.at(i).text;
                    break;
                }
            }
            if (text.isEmpty())
                m_activeCue = -1;
        }
    }
    setSubtitleText(text);
}

void Player::setSubtitleText(const QString &text)
{
    if (m_subtitleText == text)
        return;
    m_subtitleText = text;
    emit subtitleTextChanged();
}

void Player::stop()
{
    disposePipeline();
}

void Player::togglePlayPause()
{
    // A missing pipeline means playback was stopped (EOS, a stream error, or the
    // stop button). The button then acts as "play again" and rebuilds the
    // pipeline for the video that was loaded, which is also what brings the
    // waylandsink window back if it was closed.
    if (!m_pipeline) {
        if (!m_videoId.isEmpty()) {
            if (m_videoId.contains(QLatin1String("://")))
                playAddress(m_videoId);
            else
                play(m_videoId);
        }
        return;
    }
    const GstState state = GST_STATE(m_pipeline);
    gst_element_set_state(m_pipeline,
                          state == GST_STATE_PLAYING ? GST_STATE_PAUSED : GST_STATE_PLAYING);
}

void Player::setRate(double rate)
{
    rate = qBound(0.25, rate, 2.0);
    if (qFuzzyCompare(rate, m_rate))
        return;
    m_rate = rate;
    emit rateChanged();
    if (!m_pipeline)
        return;

    // Change speed by seeking to the same position with a new rate.
    gint64 position = 0;
    if (!gst_element_query_position(m_pipeline, GST_FORMAT_TIME, &position) || position < 0)
        position = 0;

    applySeek(position / GST_MSECOND, rate);
}

void Player::seek(qint64 positionMs)
{
    if (!m_pipeline || m_duration <= 0)
        return;
    positionMs = qBound<qint64>(0, positionMs, m_duration);
    m_position = positionMs;
    emit positionChanged();

    applySeek(positionMs, m_rate);
}

void Player::applySeek(qint64 positionMs, double rate)
{
    if (!m_pipeline)
        return;

    const GstSeekFlags flags =
        static_cast<GstSeekFlags>(GST_SEEK_FLAG_FLUSH | GST_SEEK_FLAG_ACCURATE);
    // playbin has no sink pads, so a seek on the top pipeline does not reach it.
    // Send the seek to each playbin (video and audio streams) instead.
    const gint64 start = positionMs * GST_MSECOND;
    const char *names[] = {"vplay", "aplay"};
    for (const char *name : names) {
        GstElement *play = gst_bin_get_by_name(GST_BIN(m_pipeline), name);
        if (!play)
            continue;
        gst_element_seek(play, rate, GST_FORMAT_TIME, flags,
                         GST_SEEK_TYPE_SET, start,
                         GST_SEEK_TYPE_SET, GST_CLOCK_TIME_NONE);
        gst_object_unref(play);
    }
}

void Player::setVolume(double volume)
{
    volume = qBound(0.0, volume, 1.0);
    if (qFuzzyCompare(volume, m_volume))
        return;
    m_volume = volume;
    emit volumeChanged();
    if (m_muted) {
        m_muted = false;
        emit mutedChanged();
    }
    applyVolume();
}

void Player::toggleMute()
{
    m_muted = !m_muted;
    emit mutedChanged();
    applyVolume();
}

void Player::toggleFullscreen()
{
    // The picture's window is the application's own (VideoWindow.qml), so
    // fullscreen is a change of that window's visibility state - the QML side
    // reacts to fullscreenChanged(). Only when the sink had to open a window of
    // its own (no embedding) is it driven through the sink's "fullscreen"
    // property.
    m_fullscreen = !m_fullscreen;
    if (m_videoSink && !m_embeddedVideo)
        g_object_set(m_videoSink, "fullscreen", m_fullscreen, nullptr);
    emit fullscreenChanged();
}

void Player::setFullscreen(bool value)
{
    if (m_fullscreen == value)
        return;
    m_fullscreen = value;
    if (m_videoSink && !m_embeddedVideo)
        g_object_set(m_videoSink, "fullscreen", m_fullscreen, nullptr);
    emit fullscreenChanged();
}

#if defined(YTGST_WAYLAND_EMBED)
// The wl_surface of a Qt window and the Wayland connection it belongs to.
static struct wl_surface *waylandSurfaceOf(QWindow *window, struct wl_display **display)
{
    if (!window)
        return nullptr;
    if (!window->handle())
        window->create();
    if (!window->handle())
        return nullptr;
    auto *waylandWindow = dynamic_cast<QtWaylandClient::QWaylandWindow *>(window->handle());
    if (!waylandWindow)
        return nullptr;
    if (display)
        *display = waylandWindow->display()->wl_display();
    return waylandWindow->wlSurface();
}
#endif

void Player::setVideoWindow(QObject *window)
{
    m_videoWindow = qobject_cast<QWindow *>(window);
}

void Player::setVideoRect(int x, int y, int width, int height)
{
    m_videoRect = QRect(x, y, width, height);
    applyVideoRect();
}

// Keeps the sink's render rectangle in step with the window: the picture fills
// the frame's inside, which moves when the window is resized or goes
// fullscreen.
void Player::applyVideoRect()
{
    if (!m_videoSink || !m_videoRect.isValid())
        return;
    if (!GST_IS_VIDEO_OVERLAY(m_videoSink))
        return;
    GstVideoOverlay *overlay = GST_VIDEO_OVERLAY(m_videoSink);
    gst_video_overlay_set_render_rectangle(overlay, m_videoRect.x(), m_videoRect.y(),
                                           m_videoRect.width(), m_videoRect.height());
    // The sink stops drawing while a resize is pending, so ask it to draw the
    // last frame again in the new size.
    gst_video_overlay_expose(overlay);
}

// Hands the picture's window to the sink so it renders into a sub-surface of
// it instead of opening a toplevel of its own. The application then owns the
// toplevel, which is what gives the picture a frame: Weston 13's desktop-shell
// draws no decorations at all, so the sink's own window could neither be
// dragged nor resized.
void Player::embedVideoIntoWindow()
{
    m_embeddedVideo = false;
    if (!m_videoSink || !m_videoWindow || !m_videoRect.isValid())
        return;

#if defined(YTGST_WAYLAND_EMBED)
    if (!GST_IS_VIDEO_OVERLAY(m_videoSink)) {
        qWarning("kodi-gst-player: this video sink has no GstVideoOverlay interface - "
                 "it draws in a window of its own");
        return;
    }

    struct wl_display *display = nullptr;
    struct wl_surface *surface = waylandSurfaceOf(m_videoWindow.data(), &display);
    if (!surface || !display) {
        qWarning("kodi-gst-player: the video window has no Wayland surface yet - "
                 "waylandsink draws in a window of its own");
        return;
    }

    // The display has to be in place first: without it the sink cannot accept
    // the surface ("application did not provide a wayland display handle") and
    // would connect on its own instead. Both go in before the sink renders its
    // first frame, because that is when it creates its window.
    GstContext *context = gst_wl_display_handle_context_new(display);
    gst_element_set_context(m_videoSink, context);
    gst_context_unref(context);

    gst_video_overlay_set_window_handle(GST_VIDEO_OVERLAY(m_videoSink),
                                        (guintptr)surface);
    m_embeddedVideo = true;
    applyVideoRect();
    qInfo("kodi-gst-player: picture embedded in the application's own window");
#else
    qWarning("kodi-gst-player: built without Wayland window embedding - waylandsink "
             "draws in a window of its own");
#endif
}

void Player::applyVolume()
{
    // The sound goes through the "volume" element of the audio chain (the video
    // branch is a plain chain with no volume of its own).
    if (m_audioVolume)
        g_object_set(m_audioVolume, "volume", m_muted ? 0.0 : m_volume, nullptr);
}

void Player::updateProgress()
{
    if (!m_pipeline)
        return;

    // Only ask the pipeline while it has settled in PLAYING. A position or
    // duration query is routed through the elements - for the audio playbin it
    // takes the playbin lock - so while the pipeline is still prerolling the
    // query blocks for as long as that state change does (tens of seconds when
    // the sound server is unresponsive). Blocking here froze the GUI thread, and
    // that same thread is the one that has to deliver the configure event
    // waylandsink waits for, so playback never started at all.
    GstState state = GST_STATE_VOID_PENDING;
    const bool settled =
        gst_element_get_state(m_pipeline, &state, nullptr, 0) == GST_STATE_CHANGE_SUCCESS
        && state == GST_STATE_PLAYING;

    if (settled) {
        // The video sink answers a position query itself, which keeps the
        // playbin and its lock out of the path.
        GstElement *positionSource = m_videoSink ? m_videoSink : m_pipeline;
        gint64 position = 0;
        if (gst_element_query_position(positionSource, GST_FORMAT_TIME, &position) && position >= 0) {
            const qint64 ms = position / GST_MSECOND;
            if (ms != m_position) {
                m_position = ms;
                emit positionChanged();
            }
        }

        gint64 duration = 0;
        if (gst_element_query_duration(m_pipeline, GST_FORMAT_TIME, &duration) && duration > 0) {
            const qint64 ms = duration / GST_MSECOND;
            if (ms != m_duration) {
                m_duration = ms;
                emit durationChanged();
            }
        }
        // The bar draws itself only once a length is known, so say whether the
        // container answered at all - filesrc's, or the playlist of an HLS
        // variant, which carries the length of the whole film.
        if ((m_localFile || m_muxedStream) && !m_durationLogged && m_duration > 0) {
            m_durationLogged = true;
            qInfo("kodi-gst-player: length of the film: %lld ms",
                  static_cast<long long>(m_duration));
        }
    }

    // Restore position/speed after a pipeline rebuild (resolution change).
    if (m_pendingSeek >= 0 && m_duration > 0) {
        const qint64 target = qBound<qint64>(0, m_pendingSeek, m_duration);
        m_pendingSeek = -1;
        m_position = target;
        emit positionChanged();
        applySeek(target, m_rate);
    }

    updateSubtitleCue();

    if (m_sinkBufferClock.isValid() && m_sinkBufferClock.elapsed() >= 2000) {
        const int total = m_sinkBuffers.load();
        const double seconds = m_sinkBufferClock.restart() / 1000.0;
        if (seconds > 0.0)
            fprintf(stderr, "kodi-gst-player: video sink: %d frames in %.1f s = %.1f fps\n",
                    total - m_sinkBuffersLast, seconds, (total - m_sinkBuffersLast) / seconds);
        m_sinkBuffersLast = total;
    }
}

void Player::handleFetchOutput()
{
    const QByteArray output = m_urlFetch.readAllStandardOutput();
    readCookiesFromFile();
    const QJsonObject obj = QJsonDocument::fromJson(output).object();

    // Available resolutions, highest first. Only offer what the format string
    // can deliver: the HLS ladder when there is one (it is what gets picked),
    // otherwise the DASH/mp4 ladder. yt-dlp reports the protocols as
    // "m3u8_native" and "https" (older releases: "m3u8"/"mp4"), so match on the
    // prefixes - a strict comparison against the wrong name rejects every format
    // and leaves the menu empty. When the hardware decodes H.264 only, every
    // stream is pinned to H.264, so other codecs must not be listed either.
    QVariantList heights;
    const bool onlyH264 = preferH264();
    const QJsonArray formats = obj.value(QStringLiteral("formats")).toArray();
    for (int pass = 0; pass < 2 && heights.isEmpty(); ++pass) {
        for (const QJsonValue &value : formats) {
            const QJsonObject format = value.toObject();
            const QString vcodec = format.value(QStringLiteral("vcodec")).toString();
            if (vcodec.isEmpty() || vcodec == QLatin1String("none"))
                continue;
            if (onlyH264 && !vcodec.startsWith(QLatin1String("avc1")))
                continue;
            const QString proto = format.value(QStringLiteral("protocol")).toString();
            const bool hls = proto.startsWith(QLatin1String("m3u8"));
            const bool dash = proto.startsWith(QLatin1String("https"))
                || proto.startsWith(QLatin1String("mp4"));
            if (pass == 0 ? !hls : !dash)
                continue;
            const int h = format.value(QStringLiteral("height")).toInt();
            if (h > 0 && !heights.contains(h))
                heights.append(h);
        }
    }
    std::sort(heights.begin(), heights.end(), [](const QVariant &a, const QVariant &b) {
        return a.toInt() > b.toInt();
    });
    if (heights != m_resolutions) {
        m_resolutions = heights;
        emit resolutionsChanged();
    }

    // Available subtitle tracks (manual first, then automatic).
    QVariantList tracks;
    QSet<QString> seen;
    QSet<QString> names;
    const QJsonObject manualSubs = obj.value(QStringLiteral("subtitles")).toObject();
    const QJsonObject autoSubs = obj.value(QStringLiteral("automatic_captions")).toObject();

    // json3 URL per language code; also used as a fallback for regional variants
    // (for example "de-DE") that are otherwise only offered as an m3u8 playlist.
    const auto collectJson3 = [](const QJsonObject &source) {
        QHash<QString, QString> map;
        for (auto it = source.constBegin(); it != source.constEnd(); ++it) {
            for (const QJsonValue &value : it.value().toArray()) {
                const QJsonObject format = value.toObject();
                if (format.value(QStringLiteral("ext")).toString() != QLatin1String("json3"))
                    continue;
                const QString url = format.value(QStringLiteral("url")).toString();
                if (!url.isEmpty())
                    map.insert(it.key(), url);
                break;
            }
        }
        return map;
    };
    const QHash<QString, QString> manualJson3 = collectJson3(manualSubs);
    const QHash<QString, QString> autoJson3 = collectJson3(autoSubs);

    const auto addTracks = [&tracks, &seen, &names](const QJsonObject &source,
                                                    const QHash<QString, QString> &json3Map,
                                                    bool autoCaptions) {
        for (auto it = source.constBegin(); it != source.constEnd(); ++it) {
            const QString code = it.key();
            if (code.isEmpty() || seen.contains(code))
                continue;
            QString json3;
            QString vtt;
            const QJsonArray formats = it.value().toArray();
            for (const QJsonValue &value : formats) {
                const QJsonObject format = value.toObject();
                const QString ext = format.value(QStringLiteral("ext")).toString();
                const QString url = format.value(QStringLiteral("url")).toString();
                if (url.isEmpty())
                    continue;
                if (ext == QLatin1String("json3") && json3.isEmpty())
                    json3 = url;
                else if (ext == QLatin1String("vtt") && vtt.isEmpty())
                    vtt = url;
            }
            if (json3.isEmpty()) {
                const QString base = code.section(QLatin1Char('-'), 0, 0).toLower();
                const auto baseIt = json3Map.constFind(base);
                if (baseIt != json3Map.constEnd())
                    json3 = baseIt.value();
            }
            if (json3.isEmpty() && vtt.isEmpty())
                continue;
            const QString name =
                autoCaptions
                    ? QStringLiteral("%1 (%2)").arg(languageName(code), QObject::tr("auto"))
                    : languageName(code);
            if (names.contains(name))
                continue;
            seen.insert(code);
            names.insert(name);
            QVariantMap track;
            track.insert(QStringLiteral("code"), code);
            track.insert(QStringLiteral("name"), name);
            track.insert(QStringLiteral("auto"), autoCaptions);
            track.insert(QStringLiteral("json3"), json3);
            track.insert(QStringLiteral("vtt"), vtt);
            tracks.append(track);
        }
    };
    addTracks(manualSubs, manualJson3, false);
    addTracks(autoSubs, autoJson3, true);
    if (tracks != m_subtitleTracks) {
        m_subtitleTracks = tracks;
        emit subtitleTracksChanged();
    }

    QString videoUrl;
    QString audioUrl;
    int actualHeight = 0;
    const QJsonArray requested = obj.value(QStringLiteral("requested_formats")).toArray();
    if (requested.size() >= 2) {
        videoUrl = requested.at(0).toObject().value(QStringLiteral("url")).toString();
        audioUrl = requested.at(1).toObject().value(QStringLiteral("url")).toString();
        actualHeight = requested.at(0).toObject().value(QStringLiteral("height")).toInt();
        m_videoProtocol = requested.at(0).toObject().value(QStringLiteral("protocol")).toString();
        m_audioProtocol = requested.at(1).toObject().value(QStringLiteral("protocol")).toString();
    } else {
        videoUrl = obj.value(QStringLiteral("url")).toString();
        actualHeight = obj.value(QStringLiteral("height")).toInt();
        m_videoProtocol = obj.value(QStringLiteral("protocol")).toString();
    }

    // Says what the resolve actually chose. formatForHeight() asks for 50 fps
    // or more first; this line is how a play is confirmed to have got it, and
    // says which of the fallbacks was taken when it did not.
    const QJsonObject chosen = requested.size() >= 2 ? requested.at(0).toObject() : obj;
    qInfo("kodi-gst-player: resolved %s %s %dp %g fps",
          chosen.value(QStringLiteral("format_id")).toString().toUtf8().constData(),
          m_videoProtocol.toUtf8().constData(), actualHeight,
          chosen.value(QStringLiteral("fps")).toDouble());

    m_loading = false;
    emit loadingChanged();

    if (videoUrl.isEmpty()) {
        emit errorOccurred(QStringLiteral("No streams found for this video"));
        return;
    }

    if (actualHeight != m_resolution) {
        m_resolution = actualHeight;
        emit resolutionChanged();
    }

    m_videoUrl = videoUrl;
    m_audioUrl = audioUrl;
    buildPipeline();
}

// Makes the audio sink able to reach the session's sound server, and reports
// whether one was found at all.
//
// The plain case needs nothing: $XDG_RUNTIME_DIR is the session's runtime
// directory and pulsesink finds pulse/native on its own. Two launcher setups
// break that, and both are handled here by naming the socket in PULSE_SERVER:
//
//   * the player inherits an XDG_RUNTIME_DIR that is not the session's. On
//     Watermelon Wine weston.service sets /home/weston, so the sound server in
//     /run/user/1000 is never looked at, even though it belongs to the same
//     user (the socket is then in /run/user/<our uid>, and libpulse accepts it
//     once it is pointed at);
//   * the player runs as root inside the user's session. libpulse refuses that
//     runtime directory ("is not owned by us"), but connects when the socket is
//     named - root may open it regardless of the permissions.
static bool prepareSoundServer()
{
    if (!qgetenv("PULSE_SERVER").isEmpty())
        return true;

    const QByteArray runtimeDir = qgetenv("XDG_RUNTIME_DIR");
    const QByteArray ownDir = QByteArrayLiteral("/run/user/") + QByteArray::number(getuid());
    struct stat info {};

    const QByteArray sessionSocket = runtimeDir + QByteArrayLiteral("/pulse/native");
    if (!runtimeDir.isEmpty()
        && ::stat(sessionSocket.constData(), &info) == 0
        && S_ISSOCK(info.st_mode) && info.st_uid == getuid())
        return true;

    const QByteArray ownSocket = ownDir + QByteArrayLiteral("/pulse/native");
    if (::stat(ownSocket.constData(), &info) == 0
        && S_ISSOCK(info.st_mode) && info.st_uid == getuid()) {
        qputenv("PULSE_SERVER", QByteArrayLiteral("unix:") + ownSocket);
        qWarning("kodi-gst-player: sound server is not in XDG_RUNTIME_DIR - using %s",
                 ownSocket.constData());
        return true;
    }

    if (getuid() == 0) {
        const QDir runUser(QStringLiteral("/run/user"));
        const QStringList entries =
            runUser.entryList(QDir::Dirs | QDir::NoDotAndDotDot, QDir::Name);
        for (const QString &entry : entries) {
            const QByteArray path = QByteArrayLiteral("/run/user/") + entry.toLocal8Bit()
                + QByteArrayLiteral("/pulse/native");
            if (::stat(path.constData(), &info) == 0 && S_ISSOCK(info.st_mode)) {
                qputenv("PULSE_SERVER", QByteArrayLiteral("unix:") + path);
                qWarning("kodi-gst-player: using the sound server of uid %u (%s)",
                         static_cast<unsigned>(info.st_uid), path.constData());
                return true;
            }
        }
    }
    return false;
}

// Picks an audio sink description that works on this system.
// PipeWire owns the HDMI device at 48 kHz on Watermelon Wine, so route the
// audio through it (pulsesink): it resamples the 44.1 kHz AAC of DASH mp4
// streams and shares the device instead of fighting for it. A direct alsasink
// cannot be used while PipeWire holds the codec ("Device or resource busy"), so
// it is only the last resort on a system without a sound server.
static QString audioSinkDescription()
{
    // The CMake flag YTGST_AUDIO_SINK (see CMakeLists.txt) decides on a build
    // for other hardware; the environment overrides it for a quick comparison
    // without a rebuild.
    const QByteArray configured = qgetenv("YTGST_AUDIO_SINK");
    const QString forced = configured.isEmpty()
        ? QStringLiteral(YTGST_AUDIO_SINK)
        : QString::fromLocal8Bit(configured);
    if (!forced.isEmpty())
        return forced;

    const char *candidates[] = {"pulsesink", "pipewiresink", "autoaudiosink", nullptr};
    for (int i = 0; candidates[i]; ++i) {
        GstElementFactory *factory = gst_element_factory_find(candidates[i]);
        if (factory) {
            gst_object_unref(factory);
            return QString(candidates[i]);
        }
    }
    return QStringLiteral(
        "audioconvert ! audioresample ! "
        "capsfilter caps=audio/x-raw,rate=48000,channels=2,format=S16LE "
        "! alsasink");
}

void Player::buildPipeline()
{
    if (m_videoUrl.isEmpty()) {
        emit errorOccurred(QStringLiteral("No streams found for this video"));
        return;
    }

    m_pipeline = gst_pipeline_new("pipe");
    m_audioPlay = nullptr;
    if (m_audioVolume) {
        gst_object_unref(m_audioVolume);
        m_audioVolume = nullptr;
    }

    // === VIDEO: an explicit chain instead of a playbin ===
    // A playbin/uridecodebin inserts a buffering queue (use-buffering=true,
    // high-percent=99, max-size-time=5 s) that stalls this board's V4L2
    // stateless H.264 decoder: the video renders very slowly while the audio
    // stays fine. An explicit chain feeds the decoder directly and plays
    // 1080p60 at a sustained 60 fps. YouTube video here is always HLS
    // (MPEG-TS segments); qtdemux handles another container (DASH mp4).
    //
    // The elements are created one by one rather than through
    // gst_parse_bin_from_description(): the demuxers only expose their pads
    // once the stream arrives and the parser cannot finish that delayed link
    // inside a bin (it logs "Delayed linking failed" and no frame ever reaches
    // the sink). The dynamic pads are linked in onHlsdemuxPadAdded() and
    // onDemuxPadAdded().
    //
    // The sink is waylandsink: it hands the decoder's dmabuf straight to the
    // session display (WAYLAND_DISPLAY / XDG_RUNTIME_DIR inherited from the
    // launcher). It draws into the picture's own window when there is one (see
    // embedVideoIntoWindow() below and VideoWindow.qml), so the picture gets a
    // frame the platform does not provide; otherwise it opens a window of its
    // own. The control panel (PlayerWindow.qml) is a transparent window and a
    // transient child of the picture's window, so the compositor keeps it just
    // above the picture. All of them belong to this process, so closing the
    // panel stops the pipeline and takes the picture's window with it.
    QString videoSinkDescription = QStringLiteral(YTGST_VIDEO_SINK);
    if (videoSinkDescription.isEmpty())
        videoSinkDescription = QStringLiteral("waylandsink name=gsink");

    // YTGST_VIDEO_SINK=<gst description> replaces the video sink chain, so the
    // sinks can be compared on a board without rebuilding (for example
    // YTGST_VIDEO_SINK=waylandsink).
    const QByteArray sinkOverride = qgetenv("YTGST_VIDEO_SINK");
    if (!sinkOverride.isEmpty())
        videoSinkDescription = QString::fromLocal8Bit(sinkOverride);

    // The decoder is a CMake flag (YTGST_VIDEO_DECODER, see CMakeLists.txt), so
    // a build for other hardware picks its own. The environment overrides it
    // without a rebuild.
    const QByteArray decoderOverride = qgetenv("YTGST_VIDEO_DECODER");
    const QString videoDecoder = decoderOverride.isEmpty()
        ? QStringLiteral(YTGST_VIDEO_DECODER)
        : QString::fromLocal8Bit(decoderOverride);

    const bool hls = m_videoProtocol.startsWith(QLatin1String("m3u8"))
        && !m_cmafVideo;
    // A film that is already on the disk (the Kodi case, see playFile()): no
    // HTTP session, no playlist - filesrc reads the file and qtdemux sniffs
    // the container, exactly the pipeline that was measured on the board at
    // 1080p60 through v4l2slh264dec.
    const bool localFile = m_localFile;
    // A stream address from the network that carries picture and sound in the
    // same segments (also the Kodi case, through playFile()): souphttpsrc on
    // the front, and the sound pad is still taken from the picture's own demux
    // instead of being fetched a second time, which is what the yt-dlp pair
    // above has to do.
    const bool muxed = m_muxedStream;
    GstElement *vplay = gst_bin_new("vplay");
    // A CMAF stream is fed by a CmafFeeder into an appsrc (see above): the
    // fragments are fetched and pushed here because this GStreamer has no fMP4
    // demuxer for hlsdemux to hand them to.
    GstElement *vsrc = gst_element_factory_make(
        localFile ? "filesrc" : (m_cmafVideo ? "appsrc" : "souphttpsrc"), "vsrc");
    GstElement *vdemux = gst_element_factory_make(hls ? "hlsdemux" : "qtdemux", "vdemux");
    GstElement *vtsdemux = hls ? gst_element_factory_make("tsdemux", "vtsdemux") : nullptr;
    relaxTsdemuxContinuity(vtsdemux);
    // The queue between the demux and the parser matches youtube-play.sh; it
    // gives the decoder a bounded, back-pressured buffer so the V4L2 stateless
    // decoder is never starved or flooded.
    //
    // It is deliberately a deep one - 10 s of compressed video, a few megabytes.
    // An HLS segment fetch that hiccups, the CDN taking a second or two, then
    // costs buffered seconds instead of the picture. At the default size (about a
    // second) the queue runs empty, the sink starves for a couple of seconds and
    // the stream jumps forward when the segment finally arrives. Measured on the
    // board by printing the content position once a second (a healthy second
    // advances by 1, a freeze shows as 0, a catch-up jump as 2 or more):
    //
    //   default queue  0! 1 1 1 1 1 1 1 0! 4 0! 1 1 ...   (freezes and jumps)
    //   10 s queue     1 1 1 1 1 1 1 1 1 1 1 1 1 1 ...     (nothing)
    //
    // The size is only a time limit: the byte and buffer limits are switched off.
    // It does not delay the start (a queue does not wait to fill) and a seek
    // flushes it like any other buffer.
    GstElement *vqueue = gst_element_factory_make("queue", "vqueue");
    if (vqueue) {
        g_object_set(vqueue,
                     "max-size-buffers", guint(0),
                     "max-size-bytes", guint(0),
                     "max-size-time", guint64(10) * GST_SECOND,
                     nullptr);
    }
    GstElement *vparse = gst_element_factory_make("h264parse", "vparse");
    GstElement *vdecoder = gst_element_factory_make(videoDecoder.toUtf8().constData(),
                                                    "vdecoder");
    GstElement *vsink = gst_parse_bin_from_description(videoSinkDescription.toUtf8().constData(),
                                                       TRUE, nullptr);
    if (!vsrc || !vdemux || (hls && !vtsdemux) || !vqueue || !vparse || !vdecoder || !vsink) {
        emit errorOccurred(QStringLiteral("Could not build the video pipeline"));
        return;
    }

    if (localFile) {
        g_object_set(vsrc, "location", m_videoUrl.toUtf8().constData(), nullptr);
    } else if (m_cmafVideo) {
        // The feeder sets format/is-live when it starts; the caps are what
        // qtdemux's sink takes for a fragmented MP4 stream.
        GstCaps *cmafCaps = gst_caps_new_simple("video/quicktime", "variant",
                                                G_TYPE_STRING, "iso", nullptr);
        g_object_set(vsrc, "caps", cmafCaps, nullptr);
        gst_caps_unref(cmafCaps);
    } else {
        g_object_set(vsrc, "location", m_videoUrl.toUtf8().constData(),
                     "user-agent",
                     "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                     "(KHTML, like Gecko) Chrome/126.0 Safari/537.36",
                     nullptr);
    }

    gst_bin_add(GST_BIN(vplay), vsrc);
    gst_bin_add(GST_BIN(vplay), vdemux);
    if (vtsdemux)
        gst_bin_add(GST_BIN(vplay), vtsdemux);
    gst_bin_add(GST_BIN(vplay), vqueue);
    gst_bin_add(GST_BIN(vplay), vparse);
    gst_bin_add(GST_BIN(vplay), vdecoder);
    gst_bin_add(GST_BIN(vplay), vsink);

    // Remember the video sink so the fullscreen state can be driven at runtime
    // through its "fullscreen" property (when it draws in a window of its own).
    // A reference is held; disposePipeline() drops it. The bin is searched
    // (gst_bin_get_by_name only sees direct children) and the element that
    // actually exposes "fullscreen" is taken, so an overridden YTGST_VIDEO_SINK
    // chain still works.
    if (m_videoSink) {
        gst_object_unref(m_videoSink);
        m_videoSink = nullptr;
    }
    GstIterator *sinkIt = gst_bin_iterate_sinks(GST_BIN(vsink));
    GValue sinkItem = G_VALUE_INIT;
    while (gst_iterator_next(sinkIt, &sinkItem) == GST_ITERATOR_OK) {
        GstElement *candidate = GST_ELEMENT(g_value_get_object(&sinkItem));
        if (g_object_class_find_property(G_OBJECT_GET_CLASS(candidate), "fullscreen")) {
            m_videoSink = GST_ELEMENT(gst_object_ref(candidate));
            g_value_reset(&sinkItem);
            break;
        }
        g_value_reset(&sinkItem);
    }
    g_value_unset(&sinkItem);
    gst_iterator_free(sinkIt);

    // The picture goes into the application's own window when there is one: the
    // window then owns the toplevel, so it has a frame, can be dragged and
    // resized, and fullscreen is a change of the window state. Only when the
    // sink had to open a window of its own is its "fullscreen" property used.
    embedVideoIntoWindow();
    if (m_videoSink && m_fullscreen && !m_embeddedVideo)
        g_object_set(m_videoSink, "fullscreen", TRUE, nullptr);

    // h264parse, the decoder and the sink have static pads and are linked right
    // away; the demuxers are linked when they announce their pads.
    bool linked = gst_element_link(vsrc, vdemux)
        && gst_element_link(vqueue, vparse)
        && gst_element_link(vparse, vdecoder)
        && gst_element_link(vdecoder, vsink);
    if (vtsdemux) {
        g_signal_connect(vdemux, "pad-added", G_CALLBACK(onHlsdemuxPadAdded), vtsdemux);
        g_signal_connect(vtsdemux, "pad-added", G_CALLBACK(onDemuxPadAdded), vqueue);
    } else {
        g_signal_connect(vdemux, "pad-added", G_CALLBACK(onDemuxPadAdded), vqueue);
    }
    if (!linked) {
        emit errorOccurred(QStringLiteral("Could not link the video pipeline"));
        return;
    }

    GstElement *vbin = vplay;
    gst_bin_add(GST_BIN(m_pipeline), vplay);

    // A CMAF stream is fed by two feeders. Their first segments are held until
    // both are ready, so the picture and the sound start on the same wall
    // clock (see CmafStartGate).
    if (m_cmafVideo || m_cmafAudio)
        m_cmafGate = new CmafStartGate(this);

    // === AUDIO taken from the picture's own demuxer ===
    // The sound of a file on the disk sits in the same container, and so does
    // the sound of an HLS variant of the stream address YouTube resolves to:
    // in both cases this branch adds its chain to the video bin and takes the
    // second pad of the demuxer. One demuxer means one set of seeks: pause,
    // rate and a bar drag move picture and sound together by construction,
    // which is what the two-window YtGst design gets from one shared pipeline.
    if ((localFile || muxed) && !m_cmafAudio) {
        if (!prepareSoundServer()) {
            // No sound server could be found (see prepareSoundServer()). Say why
            // there is no sound and play the picture alone.
            emit errorOccurred(tr("No sound server found - playing without audio."));
        } else if (qgetenv("YTGST_NO_AUDIO") == "1") {
            qWarning("kodi-gst-player: YTGST_NO_AUDIO=1 - playing without audio");
        } else {
            GstElement *aqueue = gst_element_factory_make("queue", "aqueue");
            GstElement *adecode = gst_element_factory_make("decodebin", "adecode");
            GstElement *aconvert = gst_element_factory_make("audioconvert", "aconvert");
            GstElement *aresample = gst_element_factory_make("audioresample", "aresample");
            GstElement *acaps = gst_element_factory_make("capsfilter", "acaps");
            GstElement *avolume = gst_element_factory_make("volume", "avolume");
            GstElement *asink = gst_parse_bin_from_description(
                audioSinkDescription().toUtf8().constData(), TRUE, nullptr);
            if (!aqueue || !adecode || !aconvert || !aresample || !acaps || !avolume || !asink) {
                emit errorOccurred(QStringLiteral("Could not build the audio pipeline"));
            } else {
                // The sound server owns the HDMI device at 48 kHz, 16 bit
                // stereo: hand it exactly that, and it never has to resample.
                GstCaps *audioCaps = gst_caps_new_simple("audio/x-raw",
                                                         "format", G_TYPE_STRING, "S16LE",
                                                         "rate", G_TYPE_INT, 48000,
                                                         "channels", G_TYPE_INT, 2,
                                                         nullptr);
                g_object_set(acaps, "caps", audioCaps, nullptr);
                gst_caps_unref(audioCaps);

                // A film on the disk has no fetch to hide, so one second ahead
                // of the decoder is enough slack. A stream over HTTP does: a
                // segment fetch that hiccups, the CDN taking a second or two,
                // then costs buffered seconds instead of the picture (see the
                // video queue above, which takes the same decision at 10 s).
                g_object_set(aqueue,
                             "max-size-buffers", guint(0),
                             "max-size-bytes", guint(0),
                             "max-size-time",
                             guint64(localFile ? 1 : 5) * GST_SECOND,
                             nullptr);

                for (GstElement *element : {aqueue, adecode, aconvert, aresample,
                                            acaps, avolume, asink})
                    gst_bin_add(GST_BIN(vplay), element);

                bool audioLinked = gst_element_link(aqueue, adecode)
                    && gst_element_link(aconvert, aresample)
                    && gst_element_link(aresample, acaps)
                    && gst_element_link(acaps, avolume)
                    && gst_element_link(avolume, asink);
                // The demuxer hands out the sound pad once it has read the
                // container; onAudioPadAdded() is the audio half of the pair
                // (onDemuxPadAdded() took the video pad for the decoder). Which
                // element that demuxer is depends on the container: qtdemux for
                // a file on the disk, tsdemux for the MPEG-TS segments of an
                // HLS stream - hlsdemux only ever announces one stream pad, and
                // onHlsdemuxPadAdded() links that to tsdemux.
                g_signal_connect(vtsdemux ? vtsdemux : vdemux,
                                 "pad-added", G_CALLBACK(onAudioPadAdded), aqueue);
                // decodebin autoplugs the audio decoder of the container.
                g_signal_connect(adecode, "pad-added", G_CALLBACK(onDecodebinPadAdded),
                                 aconvert);
                if (!audioLinked) {
                    emit errorOccurred(QStringLiteral("Could not link the audio pipeline"));
                } else {
                    // The bin is a child of the pipeline already, so the new
                    // elements have to be told the state their parent has.
                    for (GstElement *element : {aqueue, adecode, aconvert, aresample,
                                                acaps, avolume, asink})
                        gst_element_sync_state_with_parent(element);
                    if (m_audioVolume)
                        gst_object_unref(m_audioVolume);
                    m_audioVolume = GST_ELEMENT(gst_object_ref(avolume));
                    // m_audioPlay stays null: the audio lives inside the video
                    // bin, so onBusMessage() must not read an audio error as
                    // something that cannot stop playback.
                    m_audioPlay = nullptr;
                }
            }
        }
    } else if (!m_audioUrl.isEmpty()) {
        if (!prepareSoundServer()) {
            // No sound server could be found (see prepareSoundServer()). Say why
            // there is no sound and play the picture alone, instead of letting
            // the audio sink fail the whole pipeline with "Failed to connect:
            // Connection refused".
            emit errorOccurred(tr("No sound server found - playing without audio."));
        } else if (qgetenv("YTGST_NO_AUDIO") == "1") {
            // Debug switch: the picture alone, to tell a stutter that the audio
            // causes from one that is there anyway (see the audio comment below
            // for how to measure the picture).
            qWarning("kodi-gst-player: YTGST_NO_AUDIO=1 - playing without audio");
        } else {
            // === AUDIO: an explicit chain, built like the picture ===
            // The sound is fetched and decoded here instead of through a
            // playbin. A playbin buffers its HTTP stream in a queue of its own
            // and reports that buffering to the pipeline it lives in: whenever
            // the audio fell behind, the whole pipeline - the picture included -
            // was held back with it, which on the board showed as a steady 30
            // fps dropping to 0 fps for seconds at a time (YTGST_DEBUG_FPS=1).
            // souphttpsrc and decodebin keep no such queue. This is also the
            // shape of the board's youtube-play.sh reference pipeline, which
            // plays the same streams without a stumble.
            //
            // Both branches are in the one pipeline, so they share a clock, a
            // base time and a set of seeks: pause, rate and seeking need no
            // special care.
            const bool audioCmaf = m_cmafAudio;
            const bool audioHls = m_audioProtocol.startsWith(QLatin1String("m3u8"))
                && !audioCmaf;
            GstElement *abin = gst_bin_new("aplay");
            GstElement *asrc = gst_element_factory_make(
                audioCmaf ? "appsrc" : "souphttpsrc", "asrc");
            // A playlist is unwrapped by hlsdemux first; decodebin then
            // recognizes whatever the segments hold (MPEG-TS or fragmented
            // mp4) and autoplugs the demuxer that fits. A plain mp4/m4a URL
            // goes straight into decodebin.
            GstElement *ahls = audioHls ? gst_element_factory_make("hlsdemux", "ahls")
                                        : nullptr;
            GstElement *aqueue = gst_element_factory_make("queue", "aqueue");
            GstElement *adecode = gst_element_factory_make("decodebin", "adecode");
            GstElement *aconvert = gst_element_factory_make("audioconvert", "aconvert");
            GstElement *aresample = gst_element_factory_make("audioresample", "aresample");
            GstElement *acaps = gst_element_factory_make("capsfilter", "acaps");
            GstElement *avolume = gst_element_factory_make("volume", "avolume");
            GstElement *asink = gst_parse_bin_from_description(
                audioSinkDescription().toUtf8().constData(), TRUE, nullptr);
            if (!asrc || (audioHls && !ahls) || !aqueue || !adecode || !aconvert
                || !aresample || !acaps || !avolume || !asink) {
                emit errorOccurred(QStringLiteral("Could not build the audio pipeline"));
            } else {
                // The sound server owns the HDMI device at 48 kHz, 16 bit
                // stereo: hand it exactly that, and it never has to resample.
                GstCaps *audioCaps = gst_caps_new_simple("audio/x-raw",
                                                         "format", G_TYPE_STRING, "S16LE",
                                                         "rate", G_TYPE_INT, 48000,
                                                         "channels", G_TYPE_INT, 2,
                                                         nullptr);
                g_object_set(acaps, "caps", audioCaps, nullptr);
                gst_caps_unref(audioCaps);

                // A few seconds of slack ahead of the decoder, so a hiccup in
                // the audio fetch stays on the audio side instead of reaching
                // the shared clock - and with it the picture.
                //
                // The byte and buffer limits are what actually bound the audio-
                // only HLS path: hlsdemux hands out the raw ADTS segments
                // without usable timestamps, so a queue limited only by time
                // never fills. hlsdemux then fetches the playlist at network
                // speed and the player grows by ~12 MB/s until the board runs
                // out of memory (~100 s of playback on this board). 512
                // buffers/256 KiB is a firm ceiling and still ~15 s of this
                // audio, well over the 5 s target.
                g_object_set(aqueue,
                             "max-size-buffers", guint(512),
                             "max-size-bytes", guint(256 * 1024),
                             "max-size-time", guint64(5) * GST_SECOND,
                             nullptr);

                if (!audioCmaf)
                    g_object_set(asrc, "location", m_audioUrl.toUtf8().constData(),
                                 "user-agent",
                                 "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                                 "(KHTML, like Gecko) Chrome/126.0 Safari/537.36",
                                 nullptr);

                gst_bin_add_many(GST_BIN(abin), asrc, aqueue, adecode, aconvert,
                                 aresample, acaps, avolume, asink, nullptr);
                if (ahls)
                    gst_bin_add(GST_BIN(abin), ahls);

                bool audioLinked = gst_element_link(aconvert, aresample)
                    && gst_element_link(aresample, acaps)
                    && gst_element_link(acaps, avolume)
                    && gst_element_link(avolume, asink);
                if (ahls) {
                    // hlsdemux exposes its pad once the playlist has been read.
                    audioLinked = audioLinked && gst_element_link(asrc, ahls);
                    g_signal_connect(ahls, "pad-added", G_CALLBACK(onHlsdemuxPadAdded),
                                     aqueue);
                } else {
                    audioLinked = audioLinked && gst_element_link(asrc, aqueue);
                }
                audioLinked = audioLinked && gst_element_link(aqueue, adecode);
                // decodebin autoplugs a demuxer and a decoder and hands the
                // decoded audio over on a pad of its own.
                g_signal_connect(adecode, "pad-added", G_CALLBACK(onDecodebinPadAdded),
                                 aconvert);
                g_signal_connect(adecode, "deep-element-added",
                                 G_CALLBACK(onDecodebinDeepElementAdded), nullptr);
                if (!audioLinked) {
                    emit errorOccurred(QStringLiteral("Could not link the audio pipeline"));
                } else {
                    gst_bin_add(GST_BIN(m_pipeline), abin);
                    gst_element_sync_state_with_parent(abin);
                    // Kept so applyVolume() can set the level and so a failure
                    // that comes from the audio side can be told apart from one
                    // that should stop playback.
                    if (m_audioVolume)
                        gst_object_unref(m_audioVolume);
                    m_audioVolume = GST_ELEMENT(gst_object_ref(avolume));
                    m_audioPlay = abin;
                    // The sound's own probe, so the log carries both timelines:
                    // a drift between them is the only way to see an A/V fault
                    // that a screenshot cannot show. 240 AAC frames at 48 kHz
                    // are 5.12 s, about two video reports. The pad is volume's
                    // output: the sink itself may be a bin (autoaudiosink), and
                    // its pad name is then not "sink".
                    if (qgetenv("YTGST_DEBUG_FPS") == "1") {
                        GstPad *pad = gst_element_get_static_pad(avolume, "src");
                        if (pad) {
                            gst_pad_add_probe(pad, GST_PAD_PROBE_TYPE_BUFFER,
                                [](GstPad *, GstPadProbeInfo *info, gpointer data) -> GstPadProbeReturn {
                                    Player *player = static_cast<Player *>(data);
                                    const int count = player->m_audioSinkBuffers.fetch_add(1) + 1;
                                    if (count == 1) {
                                        const GstBuffer *buffer = GST_PAD_PROBE_INFO_BUFFER(info);
                                        fprintf(stderr,
                                                "kodi-gst-player: sound sink first buffer at wall %lld ms, pts %" GST_TIME_FORMAT "\n",
                                                static_cast<long long>(QDateTime::currentMSecsSinceEpoch()),
                                                GST_TIME_ARGS(GST_BUFFER_PTS(buffer)));
                                    }
                                    if ((count % 240) == 0) {
                                        const GstBuffer *buffer = GST_PAD_PROBE_INFO_BUFFER(info);
                                        fprintf(stderr,
                                                "kodi-gst-player: sound sink %d buffers, last pts %" GST_TIME_FORMAT "\n",
                                                count, GST_TIME_ARGS(GST_BUFFER_PTS(buffer)));
                                    }
                                    return GST_PAD_PROBE_OK;
                                },
                                this, nullptr);
                            gst_object_unref(pad);
                        }
                    }
                    if (audioCmaf) {
                        auto *feeder = new CmafFeeder(m_net, m_cmafAudioPlaylist,
                                                      asrc, QStringLiteral("sound"),
                                                      m_cmafGate, this);
                        m_feeders.append(feeder);
                        if (m_cmafGate)
                            m_cmafGate->add(feeder);
                        feeder->start();
                    }
                }
            }
        }
    }

    if (m_cmafVideo) {
        auto *feeder = new CmafFeeder(m_net, m_cmafVideoPlaylist, vsrc,
                                      QStringLiteral("picture"), m_cmafGate, this);
        m_feeders.append(feeder);
        if (m_cmafGate)
            m_cmafGate->add(feeder);
        feeder->start();
    }

    attachSinkProbe(vbin);

    applyVolume();

    gst_bus_add_signal_watch(gst_element_get_bus(m_pipeline));
    g_signal_connect(gst_element_get_bus(m_pipeline), "message",
                     G_CALLBACK(onBusMessage), this);

    // The pipeline must be started from a thread other than the GUI thread.
    // gst_element_set_state(PLAYING) blocks until the sink has prerolled;
    // waylandsink does that by asking Weston to configure its surface, and the
    // configure arrives as a Wayland message that only the GUI event loop can
    // deliver. If the state change ran on the GUI thread, the event loop would
    // be blocked in the very call that is waiting for that message - a deadlock
    // that leaves neither picture nor sound. A helper thread drives the state
    // change while the event loop stays free to service Weston.
    GstElement *pipeline = GST_ELEMENT(gst_object_ref(m_pipeline));
    QThread *starter = QThread::create([pipeline]() {
        gst_element_set_state(pipeline, GST_STATE_PLAYING);
        gst_object_unref(pipeline);
    });
    connect(starter, &QThread::finished, starter, &QObject::deleteLater);
    starter->start();

    m_duration = 0;
    m_position = 0;
    m_durationLogged = false;
    emit durationChanged();
    emit positionChanged();
    if (m_pendingSeek < 0 && !qFuzzyCompare(m_rate, 1.0))
        m_pendingSeek = 0;
    m_tick->start();
}

// With YTGST_DEBUG_FPS=1 the buffers that reach the video sink are counted and
// the rate is printed every couple of seconds. A sink that cannot keep up and a
// source that cannot deliver look the same on screen, and this tells them
// apart.
void Player::attachSinkProbe(GstElement *videoBin)
{
    if (qgetenv("YTGST_DEBUG_FPS") != "1")
        return;

    // Only the picture's sink is counted. A film that is already on the disk
    // carries its sound in the same bin, so iterating the bin's sinks would also
    // probe pulsesink: a 60 fps film printed 103 buffers a second - 60 video
    // and about 43 AAC - and the frames a second would mean nothing.
    auto probePadOf = [](GstElement *sink, Player *self) {
        GstPad *pad = gst_element_get_static_pad(sink, "sink");
        if (!pad)
            pad = gst_element_get_static_pad(sink, "video_sink");
        if (!pad)
            return;
        gst_pad_add_probe(pad, GST_PAD_PROBE_TYPE_BUFFER,
                          [](GstPad *, GstPadProbeInfo *info, gpointer data) -> GstPadProbeReturn {
                              Player *player = static_cast<Player *>(data);
                              const int count = player->m_sinkBuffers.fetch_add(1) + 1;
                              // Also report from the streaming thread: the timer
                              // in updateProgress() prints the rate on the GUI
                              // thread, so a blocked GUI would make a healthy
                              // stream look stalled in the log.
                              if (count == 1) {
                                  const GstBuffer *buffer = GST_PAD_PROBE_INFO_BUFFER(info);
                                  fprintf(stderr,
                                          "kodi-gst-player: video sink first buffer at wall %lld ms, pts %" GST_TIME_FORMAT "\n",
                                          static_cast<long long>(QDateTime::currentMSecsSinceEpoch()),
                                          GST_TIME_ARGS(GST_BUFFER_PTS(buffer)));
                              }
                              if ((count % 120) == 0) {
                                  const GstBuffer *buffer = GST_PAD_PROBE_INFO_BUFFER(info);
                                  fprintf(stderr,
                                          "kodi-gst-player: video sink %d buffers, last pts %" GST_TIME_FORMAT "\n",
                                          count, GST_TIME_ARGS(GST_BUFFER_PTS(buffer)));
                              }
                              return GST_PAD_PROBE_OK;
                          },
                          self, nullptr);
        gst_object_unref(pad);
    };

    if (m_videoSink) {
        probePadOf(m_videoSink, this);
    } else {
        GstIterator *sinks = gst_bin_iterate_sinks(GST_BIN(videoBin));
        GValue item = G_VALUE_INIT;
        while (gst_iterator_next(sinks, &item) == GST_ITERATOR_OK) {
            probePadOf(GST_ELEMENT(g_value_get_object(&item)), this);
            g_value_reset(&item);
        }
        g_value_unset(&item);
        gst_iterator_free(sinks);
    }

    m_sinkBufferClock.start();
    fprintf(stderr, "kodi-gst-player: counting video sink frames (YTGST_DEBUG_FPS=1)\n");
}

void Player::disposePipeline()
{
    // The gate holds pointers to the feeders and a timer; drop it first, then
    // the feeders, whose appsrcs live in the pipeline.
    delete m_cmafGate;
    m_cmafGate = nullptr;
    qDeleteAll(m_feeders);
    m_feeders.clear();
    if (m_tick)
        m_tick->stop();
    if (m_videoSink) {
        gst_object_unref(m_videoSink);
        m_videoSink = nullptr;
        m_embeddedVideo = false;
    }
    if (m_pipeline) {
        gst_element_set_state(m_pipeline, GST_STATE_NULL);
        // Wait for the sink to let go of the picture before anything may happen
        // to the window: the picture is drawn into sub-surfaces of the window's
        // Wayland surface, and Qt is free to destroy that surface the moment the
        // window is hidden. A sink still rendering into it - or into
        // sub-surfaces the compositor took away with it - is a protocol error.
        gst_element_get_state(m_pipeline, nullptr, nullptr, GST_SECOND);
        gst_bus_remove_signal_watch(gst_element_get_bus(m_pipeline));
        gst_object_unref(m_pipeline);
        m_pipeline = nullptr;
    }
    m_audioPlay = nullptr;
    if (m_audioVolume) {
        gst_object_unref(m_audioVolume);
        m_audioVolume = nullptr;
    }
    if (m_playing) {
        m_playing = false;
        emit playingChanged();
    }
    if (m_duration != 0) {
        m_duration = 0;
        emit durationChanged();
    }
    if (m_position != 0) {
        m_position = 0;
        emit positionChanged();
    }
}

void Player::onBusMessage(GstBus *bus, GstMessage *msg, gpointer userData)
{
    Player *self = static_cast<Player *>(userData);
    switch (GST_MESSAGE_TYPE(msg)) {
        case GST_MESSAGE_ERROR: {
            GError *error = nullptr;
            gchar *debug = nullptr;
            gst_message_parse_error(msg, &error, &debug);
            const QString message = QString::fromUtf8(error->message);
            // Without this the reason a stream fails never reaches the journal,
            // only the QML error label - and most failures happen before that.
            qWarning("kodi-gst-player: GStreamer error: %s", error->message);
            if (debug)
                qWarning("kodi-gst-player: GStreamer debug: %s", debug);
            // A failure in the audio playbin (a sound server that went away, an
            // HDMI hiccup) must not take the picture down with it: report it and
            // keep playing.
            const bool audioOnly = self->m_audioPlay
                && GST_OBJECT(msg->src) != GST_OBJECT(self->m_pipeline)
                && gst_object_has_as_ancestor(GST_OBJECT(msg->src), GST_OBJECT(self->m_audioPlay));
            g_error_free(error);
            g_free(debug);
            if (audioOnly) {
                emit self->errorOccurred(message);
                break;
            }
            self->stop();
            self->m_playing = false;
            emit self->playingChanged();
            emit self->errorOccurred(message);
            // A stream Kodi asked for is not coming back on its own: Kodi waits
            // for this process and keeps its own menu hidden while it lives, so
            // sitting open on a stream that failed left the seat dark behind a
            // black picture, with the panel still spending CPU, until the
            // process ended by itself. The hand-back is the one an ended film
            // already makes.
            if (self->m_kodiSession)
            {
                fprintf(stderr, "kodi-gst-player: the stream failed in a Kodi session - closing\n");
                emit self->endOfStream();
            }
            break;
        }
        case GST_MESSAGE_EOS:
            self->stop();
            // A film Kodi asked for - on the disk, or resolved from an address
            // it handed over - has no next segment: its end is the end of the
            // program, because Kodi waits for this process and stays hidden
            // until it goes. A stream the panel asked for itself can still be
            // started again with the play button, so there it only stops.
            if (self->m_kodiSession) {
                fprintf(stderr, "kodi-gst-player: the film ended, closing\n");
                emit self->endOfStream();
            }
            break;
        case GST_MESSAGE_STATE_CHANGED: {
            GstState oldState;
            GstState newState;
            GstState pending;
            gst_message_parse_state_changed(msg, &oldState, &newState, &pending);
            if (GST_ELEMENT(msg->src) == self->m_pipeline) {
                const bool nowPlaying = (newState == GST_STATE_PLAYING);
                if (self->m_playing != nowPlaying) {
                    self->m_playing = nowPlaying;
                    emit self->playingChanged();
                }
            }
            break;
        }
        default:
            break;
    }
    (void)bus;
}
