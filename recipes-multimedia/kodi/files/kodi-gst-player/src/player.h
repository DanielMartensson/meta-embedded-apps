#pragma once

#include <QByteArray>
#include <QElapsedTimer>
#include <QHash>
#include <QList>
#include <QObject>
#include <QPointer>
#include <QProcess>
#include <QRect>
#include <QString>
#include <QVariantList>
#include <QtQml/qqml.h>

#include <atomic>

#include <gst/gst.h>

class QTimer;
class QWindow;
class QNetworkAccessManager;
class QNetworkReply;
class CmafStartGate;

struct SubtitleCue
{
    qint64 start = 0;
    qint64 end = 0;
    QString text;
};

class Player : public QObject
{
    Q_OBJECT
    QML_ELEMENT
    Q_PROPERTY(bool playing READ playing NOTIFY playingChanged)
    Q_PROPERTY(bool loading READ loading NOTIFY loadingChanged)
    Q_PROPERTY(QString title READ title WRITE setTitle NOTIFY titleChanged)
    Q_PROPERTY(qint64 duration READ duration NOTIFY durationChanged)
    Q_PROPERTY(qint64 position READ position NOTIFY positionChanged)
    Q_PROPERTY(double rate READ rate NOTIFY rateChanged)
    Q_PROPERTY(QVariantList resolutions READ resolutions NOTIFY resolutionsChanged)
    Q_PROPERTY(int resolution READ resolution NOTIFY resolutionChanged)
    Q_PROPERTY(QVariantList subtitleTracks READ subtitleTracks NOTIFY subtitleTracksChanged)
    Q_PROPERTY(QString subtitleLanguage READ subtitleLanguage NOTIFY subtitleLanguageChanged)
    Q_PROPERTY(QString subtitleText READ subtitleText NOTIFY subtitleTextChanged)
    Q_PROPERTY(double volume READ volume NOTIFY volumeChanged)
    Q_PROPERTY(bool muted READ muted NOTIFY mutedChanged)
    Q_PROPERTY(bool fullscreen READ fullscreen NOTIFY fullscreenChanged)
    Q_PROPERTY(bool downloading READ downloading NOTIFY downloadingChanged)
    Q_PROPERTY(double downloadProgress READ downloadProgress NOTIFY downloadProgressChanged)
    Q_PROPERTY(QString downloadStatus READ downloadStatus NOTIFY downloadStatusChanged)

public:
    explicit Player(QObject *parent = nullptr);
    ~Player() override;

    bool playing() const { return m_playing; }
    bool loading() const { return m_loading; }
    QString title() const { return m_title; }
    void setTitle(const QString &title);

    qint64 duration() const { return m_duration; }
    qint64 position() const { return m_position; }
    double rate() const { return m_rate; }
    QVariantList resolutions() const { return m_resolutions; }
    int resolution() const { return m_resolution; }
    QVariantList subtitleTracks() const { return m_subtitleTracks; }
    QString subtitleLanguage() const { return m_subtitleLanguage; }
    QString subtitleText() const { return m_subtitleText; }
    double volume() const { return m_volume; }
    bool muted() const { return m_muted; }
    bool fullscreen() const { return m_fullscreen; }
    bool downloading() const { return m_downloading; }
    double downloadProgress() const { return m_downloadProgress; }
    QString downloadStatus() const { return m_downloadStatus; }

    Q_INVOKABLE void play(const QString &videoId);
    // Resolves the film at a page address: what an IPTV channel entry holds.
    // A broadcaster's own stream address is signed for one viewer and one
    // window (measured: the Dailymotion live window answers 402 s of 720p25
    // h264 and then moves on), so the list names the page and yt-dlp, which
    // knows the site, gets it.
    void playAddress(const QString &address);
    // Plays one film that is already on the disk (the Kodi case): no yt-dlp, no
    // network, the pipeline is built right away.
    Q_INVOKABLE void playFile(const QString &path);
    Q_INVOKABLE void stop();
    Q_INVOKABLE void seek(qint64 positionMs);
    Q_INVOKABLE void togglePlayPause();
    Q_INVOKABLE void setRate(double rate);
    Q_INVOKABLE void setResolution(int height);
    Q_INVOKABLE void setSubtitleLanguage(const QString &language);
    Q_INVOKABLE void setVolume(double volume);
    Q_INVOKABLE void toggleMute();
    Q_INVOKABLE void toggleFullscreen();
    // A film started already fullscreen (the Kodi case) says so directly:
    // toggling from an off state would leave the window and the flag apart.
    Q_INVOKABLE void setFullscreen(bool value);
    Q_INVOKABLE void download();

    // The picture's own window (VideoWindow.qml) and the part of it the picture
    // fills. Given those, the sink draws into a Wayland sub-surface of the
    // window instead of opening a window of its own, so the frame around the
    // picture - and with it dragging, resizing and fullscreen - belongs to the
    // application (Weston draws no window frames itself).
    Q_INVOKABLE void setVideoWindow(QObject *window);
    Q_INVOKABLE void setVideoRect(int x, int y, int width, int height);

signals:
    void playingChanged();
    void loadingChanged();
    void titleChanged();
    void durationChanged();
    void positionChanged();
    void rateChanged();
    void resolutionsChanged();
    void resolutionChanged();
    void subtitleTracksChanged();
    void subtitleLanguageChanged();
    void subtitleTextChanged();
    void volumeChanged();
    void mutedChanged();
    void fullscreenChanged();
    void downloadingChanged();
    void downloadProgressChanged();
    void downloadStatusChanged();
    void errorOccurred(const QString &message);
    // The hand-off Kodi started is over: the film on the disk reached its end,
    // or a live stream finished or failed. Kodi waits for this process, so the
    // application has to end here, not wait for the play button.
    void endOfStream();

private:
    void requestUrls();
    void handleFetchOutput();
    void handleSubtitleData(const QByteArray &data, bool autoCaptions);
    void parseVttSubtitles(const QString &vtt);
    void parseJsonSubtitles(const QByteArray &data, bool autoCaptions);
    void updateSubtitleCue();
    void setSubtitleText(const QString &text);
    void fetchSubtitle();
    void readCookiesFromFile();
    void setDownloadStatus(const QString &status);
    void readDownloadOutput();
    void buildPipeline();
    void disposePipeline();
    // A remote .m3u8: read it once, take the rung the panel asks for and the
    // sound rendition the master names, and tell CMAF from MPEG-TS by
    // EXT-X-MAP. CMAF goes to the feeders, MPEG-TS keeps hlsdemux/tsdemux.
    void resolvePlaylists(const QString &address);
    // The resolve both entry points share: it takes the address yt-dlp is
    // to be given, whether that is a watch address built from an id or the
    // page address an IPTV list carries.
    void startAt(const QString &watchUrl);
    void attachSinkProbe(GstElement *videoBin);
    void applySeek(qint64 positionMs, double rate);
    void applyVolume();
    void applyVideoRect();
    void embedVideoIntoWindow();
    void updateProgress();
    static void onBusMessage(GstBus *bus, GstMessage *msg, gpointer userData);

    GstElement *m_pipeline = nullptr;
    // The waylandsink of the built pipeline (owned by m_pipeline). Kept so the
    // fullscreen state can be driven at runtime through its "fullscreen"
    // property; cleared when the pipeline is disposed.
    GstElement *m_videoSink = nullptr;
    // The window the picture is drawn into (VideoWindow.qml) and the rectangle
    // inside it that the picture fills - the picture starts below the window's
    // own title bar. Both come from QML.
    QPointer<QWindow> m_videoWindow;
    QRect m_videoRect;
    // True while the sink draws into m_videoWindow. The sink's own "fullscreen"
    // property must not be touched then: it would act on the toplevel the sink
    // never created.
    bool m_embeddedVideo = false;
    // The video the current/last pipeline was built for, so the play button can
    // start playback again after it has been stopped (EOS, error, or the video
    // window being closed).
    QString m_videoId;
    // True when that video is a file on the disk (playFile()): filesrc instead
    // of a network source, and the sound is taken from the picture's own demuxer.
    bool m_localFile = false;
    // True when that video is a stream address instead - playFile() also takes
    // the address Kodi's YouTube plugin resolved (a ".../api/manifest/hls_variant/
    // ..." manifest, a ".m3u8" playlist, a plain mp4 over HTTP). souphttpsrc
    // reads it, and because YouTube's HLS variants carry picture and sound in
    // the same MPEG-TS segments, the sound still comes from the picture's own
    // demuxer: one clock, one base time, one set of seeks, exactly as for a
    // file on the disk.
    bool m_muxedStream = false;
    // CMAF (fragmented MP4) HLS: the seat's GStreamer has no fMP4 demuxer, so
    // the playlist is read here and the fragments are fed into an appsrc for
    // qtdemux. The two addresses are the media playlists, not the master.
    bool m_cmafVideo = false;
    bool m_cmafAudio = false;
    QString m_cmafVideoPlaylist;
    QString m_cmafAudioPlaylist;
    QList<class CmafFeeder *> m_feeders;
    CmafStartGate *m_cmafGate = nullptr;
    // True for the whole of a session Kodi started (playFile()), however the
    // film itself then arrives: Kodi hides behind the player and waits for the
    // process to end, so the end of the film has to be answered with a close,
    // not with the panel staying open the way a stream the panel started can.
    bool m_kodiSession = false;
    // The audio branch inside m_pipeline (owned by it). Kept so a failure that
    // comes from the audio side can be told apart from one that should stop
    // playback.
    GstElement *m_audioPlay = nullptr;
    // The "volume" element of the audio branch (owned by m_pipeline): the level
    // and the mute state are set there.
    GstElement *m_audioVolume = nullptr;
    // Frame counter for YTGST_DEBUG_FPS=1: how many buffers the video sink
    // actually consumed, so a sink that cannot keep up can be told apart from
    // a source that cannot deliver.
    std::atomic<int> m_sinkBuffers{0};
    std::atomic<int> m_audioSinkBuffers{0};
    QElapsedTimer m_sinkBufferClock;
    int m_sinkBuffersLast = 0;
    QProcess m_urlFetch;
    QNetworkAccessManager *m_net = nullptr;
    QNetworkReply *m_subtitleReply = nullptr;
    QTimer *m_tick = nullptr;
    bool m_playing = false;
    bool m_loading = false;
    QString m_title;
    QString m_watchUrl;
    QString m_videoUrl;
    QString m_videoProtocol;
    QString m_audioUrl;
    QString m_audioProtocol;
    qint64 m_duration = 0;
    // Set once the length of a file on the disk has reached the progress
    // bar, so the one log line about it is not repeated every 100 ms.
    bool m_durationLogged = false;
    qint64 m_position = 0;
    double m_rate = 1.0;
    QVariantList m_resolutions;
    int m_resolution = 0;
    int m_requestedHeight = 480;
    qint64 m_pendingSeek = -1;
    QVariantList m_subtitleTracks;
    QString m_subtitleLanguage;
    QString m_subtitleText;
    QString m_subtitleUrl;
    bool m_subtitleAuto = false;
    int m_subtitleRetries = 0;
    QHash<QString, QList<SubtitleCue>> m_cueCache;
    QList<SubtitleCue> m_cues;
    QByteArray m_cookieHeader;
    int m_activeCue = -1;
    double m_volume = 1.0;
    bool m_muted = false;
    bool m_fullscreen = false;
    QProcess m_download;
    bool m_downloading = false;
    bool m_downloadCancelled = false;
    double m_downloadProgress = 0.0;
    QString m_downloadStatus;
};
