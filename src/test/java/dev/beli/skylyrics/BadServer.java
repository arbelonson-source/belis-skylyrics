package dev.beli.skylyrics;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * A web server on this computer that behaves badly on purpose, for the tests of a bad network: it takes the request and
 * then (by {@link Mode}) never answers, answers with something that isn't HTTP, answers 200 with a junk body, sends half
 * of a body and hangs up, or (for "the network is back") answers properly. No real network is used. A hanging request is
 * held until {@link #release} or {@link #close}, which stands in for the timeout the real client would hit after 10 to 60 s.
 */
public final class BadServer implements AutoCloseable {
	public enum Mode {
		/** Takes the request and never answers (until released, then it hangs up). */
		HANG,
		/** Answers with bytes that aren't HTTP at all. */
		JUNK,
		/** Answers 200 with a body that isn't what was asked for. */
		JUNK_BODY,
		/** Sends the headers and half the body, then hangs up. */
		HALF_BODY,
		/** Answers properly with {@link #good}. */
		GOOD
	}

	/** The most any single call may take on the game's thread while a server hangs: a real wait lasts until the test lets the
	 * server go (seconds); a second leaves room for a busy GitHub runner's pauses without hiding one. */
	public static final long CALL_BOUND_MS = 1000;

	/** Runs {@code call} {@code times} times on this thread and returns the longest single call in milliseconds. */
	public static double slowestMs(int times, Runnable call) {
		long worst = 0;
		for (int i = 0; i < times; i++) {
			long start = System.nanoTime();
			call.run();
			worst = Math.max(worst, System.nanoTime() - start);
			if (worst > CALL_BOUND_MS * 1_000_000L) {
				break; // already too slow: no need to wait through the rest
			}
		}
		return worst / 1e6;
	}

	private final ServerSocket socket;
	private final Thread acceptor;
	private final CountDownLatch released = new CountDownLatch(1);
	private final Semaphore requests = new Semaphore(0);
	private final List<Socket> open = new ArrayList<>();
	private volatile Mode mode = Mode.HANG;
	private volatile byte[] good = new byte[0];
	private volatile String goodType = "application/json";
	private volatile boolean closed;

	public BadServer() throws IOException {
		socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
		acceptor = new Thread(this::accept, "BadServer accept");
		acceptor.setDaemon(true);
		acceptor.start();
	}

	public int port() {
		return socket.getLocalPort();
	}

	public String url(String path) {
		return "http://127.0.0.1:" + port() + path;
	}

	public void mode(Mode mode) {
		this.mode = mode;
	}

	/** What {@link Mode#GOOD} answers with. */
	public void good(byte[] body, String contentType) {
		this.good = body;
		this.goodType = contentType;
	}

	/** Waits (bounded) until {@code n} more requests have come in, so a test measures while the server really is holding one. */
	public boolean awaitRequests(int n, long timeoutMs) throws InterruptedException {
		return requests.tryAcquire(n, timeoutMs, TimeUnit.MILLISECONDS);
	}

	/** Lets every held request go: they are hung up on, as a client's timeout would end them. Later hangs end at once. */
	public void release() {
		released.countDown();
	}

	private void accept() {
		while (!closed) {
			try {
				Socket s = socket.accept();
				synchronized (open) {
					open.add(s);
				}
				Thread t = new Thread(() -> serve(s), "BadServer connection");
				t.setDaemon(true);
				t.start();
			} catch (IOException e) {
				return;
			}
		}
	}

	private void serve(Socket s) {
		try (s) {
			s.setSoTimeout(15_000);
			InputStream in = s.getInputStream();
			int tail = 0;
			while (tail != 0x0d0a0d0a) { // the end of the request's headers
				int b = in.read();
				if (b < 0) {
					return;
				}
				tail = (tail << 8) | b;
			}
			requests.release();
			OutputStream out = s.getOutputStream();
			switch (mode) {
				case HANG -> released.await();
				case JUNK -> {
					out.write(new byte[] {0, 1, (byte) 0xff, (byte) 0xfe, 'n', 'o', 't', ' ', 'h', 't', 't', 'p', '\r', '\n', '\r', '\n'});
				}
				case JUNK_BODY -> respond(out, 200, "application/json", new byte[] {0, (byte) 0xff, '<', '<', '{', '[', 0, 'x'}, -1);
				case HALF_BODY -> {
					byte[] half = new byte[600];
					java.util.Arrays.fill(half, (byte) ' ');
					byte[] start = "[{\"trackName\":\"Half".getBytes(StandardCharsets.UTF_8);
					System.arraycopy(start, 0, half, 0, start.length);
					respond(out, 200, "application/json", half, 4000);
				}
				case GOOD -> respond(out, 200, goodType, good, -1);
			}
			out.flush();
		} catch (IOException e) {
			// the client gave up first
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Writes the answer; {@code claimed} is the Content-Length to announce (-1 for the body's own length). */
	private static void respond(OutputStream out, int status, String type, byte[] body, int claimed) throws IOException {
		String head = "HTTP/1.1 " + status + " OK\r\nContent-Type: " + type + "\r\nContent-Length: "
				+ (claimed < 0 ? body.length : claimed) + "\r\nConnection: close\r\n\r\n";
		out.write(head.getBytes(StandardCharsets.ISO_8859_1));
		out.write(body);
	}

	@Override
	public void close() {
		closed = true;
		released.countDown();
		try {
			socket.close();
		} catch (IOException ignored) {
			// closing
		}
		synchronized (open) {
			for (Socket s : open) {
				try {
					s.close();
				} catch (IOException ignored) {
					// closing
				}
			}
		}
		try {
			acceptor.join(5_000);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
