# SPDX-License-Identifier: MIT
#
# plugin.video.ytdlp - YouTube (yt-dlp)
#
# The list is the only work this add-on does itself: a search is
# `yt-dlp --flat-playlist` (titles, ids, thumbnails - no format extraction), and
# every film it hands Kodi is a plain YouTube watch page. Kodi classifies that
# address as an internet stream, so the seat's playercorefactory rule gives it
# to /usr/bin/kodi-gst-player. That app names the film in the watch address
# (youtubeIdFromAddress in its player.cpp), resolves it with yt-dlp - 1080p60
# H.264 HLS on the reference film - and decodes it on the board's VPU. Nothing
# here talks to YouTube's APIs, asks for a sign-in or an API key, or reaches for
# InputStream.Adaptive.

import json
import re
import subprocess
import sys
from urllib.parse import parse_qs, urlencode

import xbmc
import xbmcgui
import xbmcplugin

HANDLE = int(sys.argv[1]) if len(sys.argv) > 1 else -1
BASE = sys.argv[0] if sys.argv else 'plugin://plugin.video.ytdlp/'
QUERY = parse_qs(sys.argv[2][1:]) if len(sys.argv) > 2 and len(sys.argv[2]) > 1 else {}

SIZE = 20


def log(msg, level=xbmc.LOGINFO):
    xbmc.log('[plugin.video.ytdlp] %s' % msg, level)


def url_for(params):
    return '%s?%s' % (BASE, urlencode(params))


def video_id(text):
    """A watch page of any shape, or a bare 11-character id, to the id."""
    text = (text or '').strip()
    m = re.search(r'(?:watch\?v=|youtu\.be/|/(?:shorts|live|embed)/)([A-Za-z0-9_-]{11})', text)
    if m:
        return m.group(1)
    if re.fullmatch(r'[A-Za-z0-9_-]{11}', text):
        return text
    return None


def watch_url(vid):
    return 'https://www.youtube.com/watch?v=%s' % vid


def ytdlp_json(args, timeout=60):
    try:
        proc = subprocess.run(
            ['yt-dlp', '--no-warnings', '--ignore-errors', '--socket-timeout', '15'] + args,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout, text=True)
    except FileNotFoundError:
        log('yt-dlp is not in PATH', xbmc.LOGERROR)
        return []
    except subprocess.TimeoutExpired:
        log('yt-dlp did not answer in %ds' % timeout, xbmc.LOGWARNING)
        return []
    entries = []
    for line in proc.stdout.splitlines():
        line = line.strip()
        if not line.startswith('{'):
            continue
        try:
            entries.append(json.loads(line))
        except ValueError:
            pass
    if proc.returncode != 0 and not entries:
        log('yt-dlp failed (%d): %s' % (proc.returncode, proc.stderr.strip()[-300:]),
            xbmc.LOGWARNING)
    return entries


def add_item(label, path, folder, thumb=None, info=None):
    li = xbmcgui.ListItem(label=label, offscreen=True)
    if thumb:
        li.setArt({'thumb': thumb, 'icon': thumb})
    if info:
        li.setInfo('video', info)
    if not folder:
        li.setProperty('IsPlayable', 'true')
    xbmcplugin.addDirectoryItem(HANDLE, path, li, isFolder=folder)


def ask(heading):
    return (xbmcgui.Dialog().input(heading, type=xbmcgui.INPUT_ALPHANUM) or '').strip()


def route_root():
    xbmcplugin.setContent(HANDLE, 'videos')
    add_item('Search YouTube...', url_for({'action': 'search'}), True)
    add_item('Open a YouTube link or ID...', url_for({'action': 'play'}), False)
    xbmcplugin.endOfDirectory(HANDLE)


def route_search():
    q = (QUERY.get('q') or [''])[0].strip() or ask('Search YouTube')
    if not q:
        xbmcplugin.endOfDirectory(HANDLE)
        return
    xbmcplugin.setContent(HANDLE, 'videos')
    add_item('Search again...', url_for({'action': 'search'}), True)
    for e in ytdlp_json(['--flat-playlist', '-j', 'ytsearch%d:%s' % (SIZE, q)]):
        vid = e.get('id')
        if not vid:
            continue
        title = e.get('title') or vid
        info = {'title': title}
        seconds = e.get('duration')
        if isinstance(seconds, (int, float)) and seconds > 0:
            info['duration'] = int(seconds)
        channel = e.get('channel') or e.get('uploader')
        if channel:
            info['artist'] = [channel]
        thumb = e.get('thumbnail')
        if not thumb:
            thumbs = e.get('thumbnails') or []
            if thumbs:
                thumb = thumbs[-1].get('url')
        # A watch page as the item's own path: Kodi plays it as an internet
        # stream, and the seat's external-player rule hands it to the VPU app.
        add_item(title, watch_url(vid), False, thumb, info)
    xbmcplugin.endOfDirectory(HANDLE)


def route_play():
    text = (QUERY.get('v') or QUERY.get('url') or [''])[0].strip()
    vid = video_id(text) if text else video_id(ask('YouTube link or video ID'))
    if not vid:
        xbmcgui.Dialog().notification('YouTube (yt-dlp)', 'No video ID found in that text')
        xbmcplugin.setResolvedUrl(HANDLE, False, xbmcgui.ListItem(offscreen=True))
        return
    log('handing watch page of %s to Kodi' % vid)
    xbmcplugin.setResolvedUrl(HANDLE, True,
                              xbmcgui.ListItem(path=watch_url(vid), offscreen=True))


action = (QUERY.get('action') or [''])[0]
if action == 'search':
    route_search()
elif action == 'play':
    route_play()
else:
    route_root()
