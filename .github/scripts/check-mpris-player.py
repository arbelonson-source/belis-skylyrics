"""Serve one local test track on an isolated D-Bus session."""

import sys
from pathlib import Path

import dbus
import dbus.service
from dbus.mainloop.glib import DBusGMainLoop
from gi.repository import GLib


class Player(dbus.service.Object):
    def __init__(self, bus, start_signal, song):
        self.start_signal = start_signal
        self.song = song
        super().__init__(bus, "/org/mpris/MediaPlayer2")

    @dbus.service.method("org.freedesktop.DBus.Properties", in_signature="s", out_signature="a{sv}")
    def GetAll(self, interface):
        if interface == "org.mpris.MediaPlayer2":
            return {"Identity": "VLC"}
        if interface != "org.mpris.MediaPlayer2.Player":
            return {}
        if not self.start_signal.exists():
            return {"PlaybackStatus": "Stopped", "Metadata": dbus.Dictionary({}, signature="sv")}
        return {
            "PlaybackStatus": "Playing",
            "Position": dbus.Int64(5_000_000),
            "Metadata": dbus.Dictionary(
                {
                    "xesam:title": "Fixture Song",
                    "xesam:artist": dbus.Array(["Fixture Artist"], signature="s"),
                    "xesam:url": self.song.as_uri(),
                    "mpris:length": dbus.Int64(80_000_000),
                    "mpris:trackid": dbus.ObjectPath("/fixture/song"),
                },
                signature="sv",
            ),
        }


DBusGMainLoop(set_as_default=True)
session = dbus.SessionBus()
name = dbus.service.BusName("org.mpris.MediaPlayer2.vlc", bus=session, do_not_queue=True)
player = Player(name, Path(sys.argv[1]), Path(sys.argv[2]).resolve())
GLib.MainLoop().run()
