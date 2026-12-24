"""Serve one local test track on an isolated D-Bus session.

The first argument is a state file, read again at every poll. Its lines: "Playing" or "Paused"; another song title (may be
empty); extras separated by spaces: "clock" lets the position run from 5 s (else it stands there), "CanGoNext=false",
"CanGoPrevious=false" and "CanSeek=false" say what the player can't do. Every control it is asked for (Next, Previous,
PlayPause, Seek, SetPosition) is written to the file "calls" beside the state file, one per line, and does nothing else.
"""

import sys
import time
from pathlib import Path

import dbus
import dbus.service
from dbus.mainloop.glib import DBusGMainLoop
from gi.repository import GLib


class Player(dbus.service.Object):
    def __init__(self, bus, start_signal, song, identity):
        self.start_signal = start_signal
        self.song = song
        self.identity = identity
        self.clock_title = None
        self.clock_start = 0.0
        super().__init__(bus, "/org/mpris/MediaPlayer2")

    def called(self, name):
        with self.start_signal.with_name("calls").open("a") as calls:
            calls.write(name + "\n")

    @dbus.service.method("org.mpris.MediaPlayer2.Player")
    def Next(self):
        self.called("Next")

    @dbus.service.method("org.mpris.MediaPlayer2.Player")
    def Previous(self):
        self.called("Previous")

    @dbus.service.method("org.mpris.MediaPlayer2.Player")
    def PlayPause(self):
        self.called("PlayPause")

    @dbus.service.method("org.mpris.MediaPlayer2.Player", in_signature="x")
    def Seek(self, offset):
        self.called("Seek")

    @dbus.service.method("org.mpris.MediaPlayer2.Player", in_signature="ox")
    def SetPosition(self, track, position):
        self.called("SetPosition")

    def position(self, title, runs):
        """Microseconds into the song: 5 s, or running on from there since this title was first asked for."""
        if not runs:
            return 5_000_000
        if title != self.clock_title:
            self.clock_title = title
            self.clock_start = time.monotonic()
        return int((5 + time.monotonic() - self.clock_start) % 80 * 1_000_000)

    @dbus.service.method("org.freedesktop.DBus.Properties", in_signature="s", out_signature="a{sv}")
    def GetAll(self, interface):
        if interface == "org.mpris.MediaPlayer2":
            return {"Identity": self.identity}
        if interface != "org.mpris.MediaPlayer2.Player":
            return {}
        if not self.start_signal.exists():
            return {"PlaybackStatus": "Stopped", "Metadata": dbus.Dictionary({}, signature="sv")}
        lines = self.start_signal.read_text().strip().split("\n")
        state, title_override, extras = (lines + ["", ""])[:3]
        extras = extras.split()
        cannot = {name: dbus.Boolean(False) for name in ("CanGoNext", "CanGoPrevious", "CanSeek") if f"{name}=false" in extras}
        return cannot | {
            "PlaybackStatus": "Paused" if state == "Paused" else "Playing",
            "Position": dbus.Int64(self.position(title_override, "clock" in extras)),
            "Metadata": dbus.Dictionary(
                {
                    "xesam:title": title_override or f"{self.identity} Fixture Song",
                    "xesam:artist": dbus.Array(["Fixture Artist"], signature="s"),
                    "xesam:url": self.song.as_uri(),
                    "mpris:length": dbus.Int64(80_000_000),
                    "mpris:trackid": dbus.ObjectPath("/fixture/changed" if title_override else "/fixture/song"),
                },
                signature="sv",
            ),
        }


DBusGMainLoop(set_as_default=True)
session = dbus.SessionBus()
identity = sys.argv[3] if len(sys.argv) > 3 else "VLC"
name = dbus.service.BusName(f"org.mpris.MediaPlayer2.{identity.lower()}", bus=session, do_not_queue=True)
player = Player(name, Path(sys.argv[1]), Path(sys.argv[2]).resolve(), identity)
GLib.MainLoop().run()
