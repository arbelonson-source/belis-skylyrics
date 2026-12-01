package dev.beli.skylyrics.lyrics;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The lyrics file a music player's own library keeps beside a song: "Song.lrc" next to "Song.flac" (LRCGET and the
 * MusicBrainz Picard plugins write them). Looked up from the address the player reports for the song (MPRIS xesam:url,
 * "file:///music/Song.flac"), and only for a local file address.
 *
 * <p>Only a plain file in the song's own folder counts: an address going up with "..", a link, a folder, a file over
 * {@link #MAX_BYTES} and one that has no timed lines are all left alone (the lyrics sites are asked, as for any song).
 * Nothing about the song leaves the computer; the file is only read.
 */
final class LocalLrc {
	private static final Logger LOG = LoggerFactory.getLogger("SkyLyrics");
	/** About 1 MB: real lyrics files are a few KB, so a bigger one is not lyrics (or is somebody's trap). */
	static final int MAX_BYTES = 1024 * 1024;
	/** What may follow the song's name, in this order. ".txt" counts only when it has timed lines like the others. */
	private static final String[] ENDINGS = {".lrc", ".LRC", ".txt"};

	private LocalLrc() {
	}

	/** Whether the player reported a file on this computer ("file:///..." or "file://localhost/..."). */
	static boolean isFileAddress(@Nullable String uri) {
		return uri != null && uri.regionMatches(true, 0, "file://", 0, 7);
	}

	/**
	 * The text of the song's lrc, or null when there is none to use. The text has at least one timed line.
	 *
	 * @param uri the address the player reported for the song
	 */
	static @Nullable String read(@Nullable String uri) {
		Path song = songFile(uri);
		if (song == null) {
			return null;
		}
		String name = song.getFileName().toString();
		int dot = name.lastIndexOf('.');
		// "Song.flac" -> "Song"; a name with no ending ("Song") or a dot in the middle of words ("Vol. 2 - Song") has no lrc name
		if (dot <= 0 || !ending(name.substring(dot + 1))) {
			return null;
		}
		String stem = name.substring(0, dot);
		Path folder = song.getParent();
		if (folder == null) {
			return null;
		}
		for (String ending : ENDINGS) {
			try {
				String text = readFile(folder.resolve(stem + ending));
				if (text != null && timed(text)) {
					return text;
				}
			} catch (IOException | InvalidPathException | SecurityException e) {
				LOG.debug("Couldn't read the lyrics file beside a song: {}", e.toString()); // the next ending, then the sites
			}
		}
		return null;
	}

	/** A file ending ("flac", "mp3"): a few letters or digits, so "2 - Song" in "Vol. 2 - Song" isn't one. */
	private static boolean ending(String s) {
		if (s.isEmpty() || s.length() > 5) {
			return false;
		}
		for (int i = 0; i < s.length(); i++) {
			if (!Character.isLetterOrDigit(s.charAt(i))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The song's file as this computer names it, or null for anything but a file address of this computer that goes straight
	 * to a file: no other machine's share, no ".." (also written "%2e%2e" or with an escaped slash).
	 */
	static @Nullable Path songFile(@Nullable String uri) {
		if (!isFileAddress(uri)) {
			return null;
		}
		String path;
		try {
			URI u = new URI(uri);
			String authority = u.getAuthority();
			if (authority != null && !authority.isEmpty() && !authority.equalsIgnoreCase("localhost")) {
				return null; // a file on another machine
			}
			path = u.getPath(); // %-escapes decoded as UTF-8: spaces, Hebrew, Japanese
		} catch (URISyntaxException e) {
			// A player that didn't escape its spaces ("file:///music/Band - Song.mp3"): the rest is the path as it is
			String rest = uri.substring("file://".length());
			if (rest.regionMatches(true, 0, "localhost/", 0, 10)) {
				rest = rest.substring("localhost".length());
			}
			path = rest;
		}
		if (path == null || !path.startsWith("/") || path.indexOf('\0') >= 0) {
			return null;
		}
		try {
			// Through a file URI so a Windows "/C:/music/x" becomes its drive path too (the tests run there)
			Path file = Path.of(new URI("file", null, path, null));
			if (!file.isAbsolute() || file.getFileName() == null) {
				return null;
			}
			for (Path part : file) {
				if (part.toString().equals("..")) {
					return null;
				}
			}
			return file;
		} catch (URISyntaxException | IllegalArgumentException | java.nio.file.FileSystemNotFoundException e) {
			return null;
		}
	}

	/** The file's text, or null when it isn't a plain file (a link, a folder, a pipe), is over the limit, or isn't text. */
	private static @Nullable String readFile(Path file) throws IOException {
		BasicFileAttributes attributes;
		try {
			attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
		} catch (java.nio.file.NoSuchFileException e) {
			return null;
		}
		if (!attributes.isRegularFile() || attributes.size() > MAX_BYTES) {
			return null;
		}
		byte[] bytes;
		// Opened without following a link too: one swapped in since the check above fails here instead of being read
		try (InputStream in = Files.newInputStream(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
			bytes = in.readNBytes(MAX_BYTES + 1); // the file may have grown, or lie about its size
		}
		return bytes.length > MAX_BYTES ? null : decode(bytes);
	}

	/** UTF-8 (the usual), or UTF-16 with its byte order mark (Notepad's "Unicode"); anything else isn't text we can read. */
	private static @Nullable String decode(byte[] bytes) {
		java.nio.charset.Charset charset = StandardCharsets.UTF_8;
		int skip = 0;
		if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
			charset = StandardCharsets.UTF_16BE;
			skip = 2;
		} else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
			charset = StandardCharsets.UTF_16LE;
			skip = 2;
		}
		try {
			return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
					.decode(ByteBuffer.wrap(bytes, skip, bytes.length - skip)).toString();
		} catch (CharacterCodingException e) {
			return null;
		}
	}

	/** Whether the text has at least one timed lyric line (a file of only tags, or plain words, has none). */
	private static boolean timed(String text) {
		Lyrics lyrics = LrcParser.parseSynced(text);
		return lyrics.synced() && !lyrics.isEmpty();
	}
}
