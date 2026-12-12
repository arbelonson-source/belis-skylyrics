"""Serve one local test track on an isolated D-Bus session."""

import sys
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
        super().__init__(bus, "/org/mpris/MediaPlayer2")

    @dbus.service.method("org.freedesktop.DBus.Properties", in_signature="s", out_signature="a{sv}")
    def GetAll(self, interface):
        if interface == "org.mpris.MediaPlayer2":
            return {"Identity": self.identity}
        if interface != "org.mpris.MediaPlayer2.Player":
            return {}
        if not self.start_signal.exists():
            return {"PlaybackStatus": "Stopped", "Metadata": dbus.Dictionary({}, signature="sv")}
        state, _, title_override = self.start_signal.read_text().strip().partition("\n")
        return {
            "PlaybackStatus": "Paused" if state == "Paused" else "Playing",
            "Position": dbus.Int64(5_000_000),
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
