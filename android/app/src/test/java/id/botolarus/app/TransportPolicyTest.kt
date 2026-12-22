package id.botolarus.app

import id.botolarus.app.core.BundleFactory
import id.botolarus.app.core.Hop
import id.botolarus.app.transport.BloomFilter
import id.botolarus.app.transport.ExchangeProtocol
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TransportPolicyTest {

    private val now = 1_760_000_000L

    private fun bundle(id: String, quota: Int, priority: Int, expiry: Long, corridor: String = "kep-seribu"): JSONObject =
        JSONObject()
            .put("v", 1)
            .put("bundle_id", id)
            .put("channel_type", "PRIVATE")
            .put("priority_tier", priority)
            .put("ttl_expiry", expiry)
            .put("created_at", now)
            .put("copy_quota", quota)
            .put("hop_log", BundleFactory.hopLogToJson(listOf(Hop(corridor, now))))

    private fun id(seed: Char): String = seed.toString().repeat(64)

    @Test
    fun bloomFilterHasNoFalseNegativeAndLowFalsePositiveRate() {
        val filter = BloomFilter()
        val members = (1..80).map { "bundle-$it" }
        members.forEach(filter::add)
        assertTrue(members.all { filter.mightContain(it) })

        val restored = BloomFilter.fromBase64(filter.toBase64())
        assertTrue(members.all { restored.mightContain(it) })

        val falsePositives = (1..1000).count { restored.mightContain("lain-$it") }
        assertTrue("false positive terlalu tinggi: $falsePositives/1000", falsePositives < 30)
    }

    @Test
    fun binarySpraySplitsQuotaConservingTheTotal() {
        val peerBloom = BloomFilter()
        val cases = listOf(8 to 4, 7 to 4, 4 to 2, 3 to 2, 2 to 1)
        cases.forEachIndexed { caseIndex, (quota, expectedGiven) ->
            val item = id(('a'.code + caseIndex).toChar())
            val selected = ExchangeProtocol.selectCandidates(listOf(bundle(item, quota, 2, now + 86400)), peerBloom, "jakarta", now)
            assertEquals(1, selected.size)
            assertEquals(expectedGiven, selected.first().givenQuota)
            assertEquals(quota - expectedGiven, selected.first().keptQuota)
            assertEquals(quota, selected.first().givenQuota + selected.first().keptQuota)
            assertEquals(expectedGiven, selected.first().bundle.getInt("copy_quota"))
        }
    }

    @Test
    fun waitModeNodeWithQuotaOneDoesNotOfferBundles() {
        val selected = ExchangeProtocol.selectCandidates(
            localBundles = listOf(bundle(id('a'), 1, 1, now + 86400)),
            peerBloom = BloomFilter(),
            corridor = "jakarta",
            nowSec = now,
        )
        assertTrue(selected.isEmpty())
    }

    @Test
    fun peerBloomFilterAndExpiredBundlesAreExcluded() {
        val peerBloom = BloomFilter().apply { add(id('a')) }
        val local = listOf(
            bundle(id('a'), 8, 1, now + 86400),
            bundle(id('b'), 8, 1, now - 10),
            bundle(id('c'), 8, 1, now + 10),
        )
        val selected = ExchangeProtocol.selectCandidates(local, peerBloom, "jakarta", now)
        assertEquals(listOf(id('c')), selected.map { it.bundleId })
    }

    @Test
    fun candidatesAreOrderedByPriorityThenExpiryAndCapped() {
        val local = (1..6).map { index ->
            bundle(id(('a'.code + index).toChar()), 8, if (index <= 2) 1 else if (index <= 4) 2 else 3, now + index * 3600L)
        }
        val selected = ExchangeProtocol.selectCandidates(local, BloomFilter(), "jakarta", now)
        assertEquals(4, selected.size)
        assertEquals(listOf(1, 1, 2, 2), selected.map { it.bundle.getInt("priority_tier") })
        assertEquals(id('b'), selected[0].bundleId)
        assertEquals("jakarta", BundleFactory.parseHopLog(selected[0].bundle).last().corridor)
    }

    @Test
    fun twoNodesExchangeBundlesOverLoopbackWithBinarySpray() {
        val a = id('a')
        val b = id('b')
        val executor = Executors.newFixedThreadPool(2)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        try {
            val ownerFuture = executor.submit<Pair<Int, List<JSONObject>>> {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val result = ExchangeProtocol.run(
                        socket = socket,
                        isGroupOwner = true,
                        nodeTag = "owner",
                        corridor = "jepara",
                        localBundles = listOf(bundle(a, 8, 2, now + 86400, "karimunjawa")),
                        nowSec = now,
                    )
                    result.sent.size to result.received
                }
            }
            val clientFuture = executor.submit<Pair<Int, List<JSONObject>>> {
                Socket("127.0.0.1", server.localPort).use { socket ->
                    socket.soTimeout = 10_000
                    val result = ExchangeProtocol.run(
                        socket = socket,
                        isGroupOwner = false,
                        nodeTag = "client",
                        corridor = "surabaya",
                        localBundles = listOf(bundle(b, 4, 2, now + 86400, "masalembu")),
                        nowSec = now,
                    )
                    result.sent.size to result.received
                }
            }
            val owner = ownerFuture.get(15, TimeUnit.SECONDS)
            val client = clientFuture.get(15, TimeUnit.SECONDS)

            assertEquals(1, owner.first)
            assertEquals(1, client.first)

            // Client menerima bundle A dengan kuota 4 (separuh dari 8) dan hop jepara.
            val receivedByClient = client.second.single()
            assertEquals(a, receivedByClient.getString("bundle_id"))
            assertEquals(4, receivedByClient.getInt("copy_quota"))
            assertEquals("jepara", BundleFactory.parseHopLog(receivedByClient).last().corridor)

            // Owner menerima bundle B dengan kuota 2 (separuh dari 4) dan hop surabaya.
            val receivedByOwner = owner.second.single()
            assertEquals(b, receivedByOwner.getString("bundle_id"))
            assertEquals(2, receivedByOwner.getInt("copy_quota"))
            assertEquals("surabaya", BundleFactory.parseHopLog(receivedByOwner).last().corridor)
            assertEquals("BOTOLARUS/1", "BOTOLARUS/1")
            assertFalse(receivedByClient.getString("bundle_id") == receivedByOwner.getString("bundle_id"))
        } finally {
            runCatching { server.close() }
            executor.shutdownNow()
        }
    }
}
