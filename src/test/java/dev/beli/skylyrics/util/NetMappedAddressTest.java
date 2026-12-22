package dev.beli.skylyrics.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.Inet6Address;
import java.net.InetAddress;

import org.junit.jupiter.api.Test;

/**
 * A name looked up in DNS can answer with an IPv6 address that only wraps an IPv4 one (::ffff:a.b.c.d). Java's lookup hands
 * that over as an Inet6Address, whose own checks know nothing of the IPv4 inside, while a connection to it reaches the IPv4
 * address. So a redirect from a lyrics or cover site to such a name must count as local when the wrapped address is.
 * (InetAddress.getByName("::ffff:127.0.0.1") turns the text into an Inet4Address by itself, so NetTest never saw this.)
 */
class NetMappedAddressTest {
	/** The address as DNS gives it: an Inet6Address holding ::ffff:a.b.c.d, not turned into an Inet4Address. */
	private static InetAddress mapped(int a, int b, int c, int d) throws Exception {
		byte[] bytes = new byte[16];
		bytes[10] = (byte) 0xFF;
		bytes[11] = (byte) 0xFF;
		bytes[12] = (byte) a;
		bytes[13] = (byte) b;
		bytes[14] = (byte) c;
		bytes[15] = (byte) d;
		InetAddress address = Inet6Address.getByAddress(null, bytes, -1);
		assertTrue(address instanceof Inet6Address, "the test needs the IPv6 form, as DNS gives it");
		return address;
	}

	/** ::ffff:0:a.b.c.d, the IPv4-translated form (RFC 2765), which also carries the IPv4 address in its last four bytes. */
	private static InetAddress translated(int a, int b, int c, int d) throws Exception {
		byte[] bytes = new byte[16];
		bytes[8] = (byte) 0xFF;
		bytes[9] = (byte) 0xFF;
		bytes[12] = (byte) a;
		bytes[13] = (byte) b;
		bytes[14] = (byte) c;
		bytes[15] = (byte) d;
		return Inet6Address.getByAddress(null, bytes, -1);
	}

	@Test
	void aWrappedLocalIpv4AddressIsLocal() throws Exception {
		assertTrue(Net.isLocal(mapped(127, 0, 0, 1)), "loopback");
		assertTrue(Net.isLocal(mapped(192, 168, 1, 1)), "home router");
		assertTrue(Net.isLocal(mapped(10, 0, 0, 5)), "private network");
		assertTrue(Net.isLocal(mapped(169, 254, 169, 254)), "link-local (cloud metadata)");
		assertTrue(Net.isLocal(mapped(100, 64, 0, 1)), "carrier-grade NAT, Tailscale");
		assertTrue(Net.isLocal(mapped(0, 0, 0, 0)), "this host");
		assertTrue(Net.isLocal(translated(127, 0, 0, 1)), "translated loopback");
		assertTrue(Net.isLocal(translated(192, 168, 0, 1)), "translated home router");
	}

	@Test
	void aWrappedPublicIpv4AddressIsNot() throws Exception {
		assertFalse(Net.isLocal(mapped(8, 8, 8, 8)));
		assertFalse(Net.isLocal(mapped(1, 1, 1, 1)));
		assertFalse(Net.isLocal(translated(8, 8, 8, 8)));
	}
}
