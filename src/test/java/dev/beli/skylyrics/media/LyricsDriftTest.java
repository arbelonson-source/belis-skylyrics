package dev.beli.skylyrics.media;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.beli.skylyrics.config.SkyLyricsConfig;
import dev.beli.skylyrics.lyrics.LyricLine;
import dev.beli.skylyrics.lyrics.Lyrics;
import dev.beli.skylyrics.render.LyricsRenderer;
import org.junit.jupiter.api.Test;

/**
 * Whether the lyrics stay in time with the song over five minutes: a made-up player (drifting clock, late and bunched
 * answers, seeks, a pause, a song change, an old position now and then) is read twice a second as the game does, and
 * every 16 ms the line the mod would show is held against the line the player is really at. All on a pretend clock:
 * nothing here may read System.nanoTime for a frame, or a slow CI machine pausing the test between two readings shows up
 * as a line gone for one frame (once on Windows CI, 2026-12-24).
 */
class LyricsDriftTest {
	private static final long FRAME_MS = 16;
	private static final long POLL_MS = 500;
	private static final long END_MS = 300_000;
	private static final long SEEK_FORWARD_AT = 60_000;
	private static final long SEEK_BACK_AT = 130_000;
	private static final long PAUSE_AT = 180_000;
	private static final long RESUME_AT = 190_000;
	private static final long NEXT_SONG_AT = 240_000;
	private static final long[] EVENTS = {0, SEEK_FORWARD_AT, SEEK_BACK_AT, PAUSE_AT, RESUME_AT, NEXT_SONG_AT};
	/** How far behind the true line the shown one may be: 150 ms, and the frame it takes to draw it. */
	private static final long MAX_LAG_MS = 150 + FRAME_MS;
	private static final long START_NANOS = 1_000_000_000_000L;
	private static final long LENGTH_MS = 400_000;

	/** The player's own idea of where it is, at any moment of our clock. */
	private record Truth(double drift) {
		boolean playing(long t) {
			return t < PAUSE_AT || t >= RESUME_AT;
		}

		int song(long t) {
			return t < NEXT_SONG_AT ? 0 : 1;
		}

		long position(long t) {
			double rate = 1 + drift;
			if (t >= NEXT_SONG_AT) {
				return Math.round((t - NEXT_SONG_AT) * rate);
			}
			long played = t >= RESUME_AT ? t - (RESUME_AT - PAUSE_AT) : Math.min(t, PAUSE_AT);
			double pos = played * rate;
			if (t >= SEEK_FORWARD_AT) {
				pos += 45_000;
			}
			if (t >= SEEK_BACK_AT) {
				pos -= 30_000;
			}
			return Math.round(pos);
		}
	}

	private static Lyrics madeUpLyrics(long seed) {
		Random random = new Random(seed);
		List<LyricLine> lines = new ArrayList<>();
		for (long t = 2_000; t < LENGTH_MS; t += 3_000 + random.nextInt(3_001)) {
			lines.add(new LyricLine(t, "made up line " + lines.size(), ""));
		}
		return new Lyrics(lines, true, false);
	}

	private static Track track(int song) {
		return new Track("Made Up Song " + song, "Made Up Band", "", LENGTH_MS, "", "spotify");
	}

	/** What the reader would hand the tracker when asked at {@code t}. */
	private interface Player {
		Snapshot read(long t);
	}

	private static Snapshot at(long t, Track track, long position, boolean playing) {
		return new Snapshot(track, position, playing, START_NANOS + t * 1_000_000);
	}

	/** Answers with where it is right now, give or take 20 ms, as an MPRIS player does. */
	private static Player live(Truth truth, boolean oldPositions) {
		Random random = new Random(7);
		int[] reads = new int[1];
		return t -> {
			int n = ++reads[0];
			// Now and then an answer that was overtaken: where the song was 900 ms ago
			long of = oldPositions && n % 41 == 20 ? Math.max(0, t - 900) : t;
			long wobble = random.nextInt(41) - 20;
			return at(t, track(truth.song(of)), Math.max(0, truth.position(of) + wobble), truth.playing(of));
		};
	}

	/**
	 * Writes its position about once a second (now and then late, or twice in a moment), stamped with when, and the
	 * Windows reader makes of it what it makes of any such player.
	 */
	private static Player timeline(Truth truth, boolean oldReports) {
		Random random = new Random(11);
		List<long[]> writes = new ArrayList<>(); // when it was written
		long t = 0;
		int event = 0;
		while (t <= END_MS) {
			while (event < EVENTS.length && EVENTS[event] <= t) {
				writes.add(new long[] {EVENTS[event++]}); // it writes at once on a seek, pause or new song
			}
			writes.add(new long[] {t});
			int kind = random.nextInt(20);
			long gap = kind == 0 ? 2_200 : kind == 1 ? 80 : 900 + random.nextInt(201);
			t += gap;
		}
		writes.sort((a, b) -> Long.compare(a[0], b[0]));
		Map<String, WindowsMediaSource.Seen> seen = new HashMap<>();
		int[] reads = new int[1];
		return now -> {
			int latest = 0;
			while (latest + 1 < writes.size() && writes.get(latest + 1)[0] <= now) {
				latest++;
			}
			// Now and then the report before the latest one comes again
			if (oldReports && ++reads[0] % 41 == 20 && latest > 0) {
				latest--;
			}
			long written = writes.get(latest)[0];
			JsonObject session = new JsonObject();
			session.addProperty("id", "Spotify.exe");
			session.addProperty("index", 0);
			session.addProperty("status", truth.playing(written) ? "Playing" : "Paused");
			session.addProperty("title", track(truth.song(written)).title());
			session.addProperty("artist", "Made Up Band");
			session.addProperty("album", "Made Up Album");
			session.addProperty("startMs", 0);
			session.addProperty("endMs", LENGTH_MS);
			session.addProperty("positionMs", truth.position(written));
			session.addProperty("updatedMs", 1_700_000_000_000L + written);
			JsonArray sessions = new JsonArray();
			sessions.add(session);
			JsonObject reply = new JsonObject();
			reply.add("sessions", sessions);
			Map<String, WindowsMediaSource.Seen> after = new HashMap<>();
			WindowsMediaSource.Session s = WindowsMediaSource.sessions(reply, 1_700_000_000_000L + now, now, seen, after).getFirst();
			seen.clear();
			seen.putAll(after);
			return at(now, s.track(), s.positionMs(), s.playing());
		};
	}

	private static final class Handed implements MediaSource {
		volatile Snapshot next = Snapshot.NOTHING;
		final Semaphore taken = new Semaphore(0);

		@Override
		public Snapshot poll() {
			return next;
		}

		@Override
		public void playPause() {
			taken.release();
		}

		@Override
		public void next() {
		}

		@Override
		public void previous() {
		}

		@Override
		public String displayName() {
			return "Handed";
		}
	}

	private static final class Result {
		long worstLag;
		long worstLagAt;
		long worstLead;
		long lagFrames;
		final List<String> flickers = new ArrayList<>();

		@Override
		public String toString() {
			return "worst lag " + worstLag + " ms (at " + worstLagAt + " ms), " + lagFrames + " frames more than " + MAX_LAG_MS
					+ " ms behind, worst early " + worstLead + " ms, " + flickers.size() + " flickers " + flickers.stream().limit(5).toList();
		}
	}

	private static Result play(Truth truth, Player player) throws InterruptedException {
		SkyLyricsConfig cfg = new SkyLyricsConfig();
		Lyrics[] lyrics = {madeUpLyrics(1), madeUpLyrics(2)};
		Handed source = new Handed();
		MediaTracker tracker = new MediaTracker(source, () -> false);
		Result result = new Result();
		Random random = new Random(3);
		try {
			long due = 0; // when the next answer is in
			long answered = -1; // when the last one was
			Track shownTrack = Track.NONE;
			int shown = -1;
			int wentBackFrom = -1;
			long wentBackAt = 0;
			for (long t = 0; t < END_MS; t += FRAME_MS) {
				while (due <= t) {
					source.next = player.read(due);
					tracker.refresh();
					tracker.playPause(); // runs after the read on the tracker's own thread
					assertTrue(source.taken.tryAcquire(10, TimeUnit.SECONDS), "the tracker stopped reading");
					answered = due;
					// Half a second after the last one, a little late as a rule, now and then very late or at once
					int kind = random.nextInt(30);
					due += kind == 0 ? 1_400 : kind == 1 ? 30 : POLL_MS + random.nextInt(60);
				}
				Snapshot s = tracker.snapshot();
				if (s.track().isNone()) {
					continue;
				}
				// Asked on the pretend clock, not System.nanoTime: a pause of the test's own thread (a slow CI machine, a
				// garbage collection) between two readings of the real clock moved one frame on and showed a flicker
				long position = MediaTracker.positionAt(s, START_NANOS + t * 1_000_000);
				int song = s.track().title().endsWith("1") ? 1 : 0;
				int line = lyrics[song].indexAt(LyricsRenderer.songTime(position, cfg, s.track()));
				if (!s.track().sameSong(shownTrack)) {
					shownTrack = s.track();
					wentBackFrom = -1;
					shown = line;
				}
				// A seek, pause or new song is excused until the player has been read since
				long event = 0;
				for (long e : EVENTS) {
					if (e <= t) {
						event = e;
					}
				}
				if (answered < event + 1 || t - event < FRAME_MS) {
					shown = line;
					wentBackFrom = -1;
					continue;
				}
				if (line < shown) {
					wentBackFrom = shown;
					wentBackAt = t;
				} else if (wentBackFrom >= 0 && line >= wentBackFrom) {
					if (t - wentBackAt <= 1_000) {
						result.flickers.add("line " + wentBackFrom + " gone for " + (t - wentBackAt) + " ms at " + wentBackAt);
					}
					wentBackFrom = -1;
				}
				shown = line;
				Lyrics real = lyrics[truth.song(t)];
				long time = LyricsRenderer.songTime(truth.position(t), cfg, track(truth.song(t)));
				int right = real.indexAt(time);
				if (song == truth.song(t) && line < right) {
					long lag = time - real.get(line + 1).timeMs();
					if (lag > result.worstLag) {
						result.worstLag = lag;
						result.worstLagAt = t;
					}
					if (lag > MAX_LAG_MS) {
						result.lagFrames++;
					}
				} else if (song == truth.song(t) && line > right) {
					result.worstLead = Math.max(result.worstLead, real.get(line).timeMs() - time);
				}
			}
		} finally {
			tracker.shutdown();
		}
		return result;
	}

	/** Seeks, a pause and a new song, with the player's clock agreeing with ours (or nearly). */
	@Test
	void aPlayerThatKeepsOurTimeIsFollowed() throws InterruptedException {
		inTime(false, 0, 0.001, -0.001);
	}

	/** A player running 1 or 2% faster or slower than our clock: the small differences add up and must be taken out. */
	@Test
	void aPlayerWhoseClockDriftsIsFollowed() throws InterruptedException {
		inTime(false, 0.01, -0.01, 0.02, -0.02);
	}

	/** Now and then the player's answer is an old one. */
	@Test
	void anOldPositionNowAndThenDoesNotThrowTheLyricsBack() throws InterruptedException {
		inTime(true, 0, 0.001, -0.001, 0.01, -0.01, 0.02, -0.02);
	}

	private static void inTime(boolean oldPositions, double... drifts) throws InterruptedException {
		StringBuilder wrong = new StringBuilder();
		for (double drift : drifts) {
			Truth truth = new Truth(drift);
			for (boolean timeline : new boolean[] {false, true}) {
				Result r = play(truth, timeline ? timeline(truth, oldPositions) : live(truth, oldPositions));
				if (r.worstLag > MAX_LAG_MS || !r.flickers.isEmpty()) {
					wrong.append("\n").append(timeline ? "timeline" : "live").append(" player, drift ").append(drift).append(": ").append(r);
				}
			}
		}
		assertTrue(wrong.isEmpty(), wrong.toString());
	}
}
