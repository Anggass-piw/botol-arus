package id.botolarus.app

import id.botolarus.app.core.CryptoBox
import id.botolarus.app.transport.ExchangeProtocol
import id.botolarus.app.transport.RelayCustody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class RelayCustodyTest {
    private class Device {
        private val keys = CryptoBox.ed25519KeyPair()
        val id = CryptoBox.toBase64(keys.second)
        val disk = java.util.concurrent.ConcurrentHashMap<String, String>()
        fun custody() = RelayCustody(id, CryptoBox.toBase64(keys.first),
            { disk[it]?.let { s -> JSONObject(s) } }, { k, v -> disk[k] = v.toString() })
        fun get() = JSONObject(disk.getValue("b"))
    }

    private fun origin() = Device().also {
        it.disk["b"] = JSONObject().put("bundle_id", "b").put("signer_public_key", it.id)
            .put("copy_quota", 8).put("ttl_expiry", 4000000000L).put("hop_log", JSONArray()).toString()
    }

    private fun give(a: Device, b: Device): JSONObject? {
        val out = a.get()
        return if (a.custody().delegate("b", b.id, out)) out else null
    }

    @Test fun socketTransferCarriesProof() {
        val a = origin()
        val b = Device()
        val server = ServerSocket(0)
        var got: List<JSONObject> = emptyList()
        val t = thread {
            got = ExchangeProtocol.run(server.accept(), false, "b", "jepara", emptyList(), custody = b.custody()).received
        }
        ExchangeProtocol.run(Socket("127.0.0.1", server.localPort), true, "a", "jepara", listOf(a.get()), custody = a.custody())
        t.join(5000)
        server.close()
        assertEquals(1, got.size)
        assertEquals(true, b.custody().accept(got[0]))
        assertEquals(4, got[0].getInt("copy_quota"))
        assertEquals(4, a.get().getInt("copy_quota"))
    }

    @Test fun restartAndRepeatDoNotDuplicate() {
        val a = origin()
        val b = Device()
        assertEquals(true, give(a, b) != null)
        assertEquals(true, give(a, b) == null)
        assertEquals(2, give(a, Device())!!.getInt("copy_quota"))
    }

    @Test fun concurrentAttemptsStayWithinBudget() {
        val a = origin()
        val given = java.util.concurrent.atomic.AtomicInteger()
        List(12) { thread { give(a, Device())?.let { given.addAndGet(it.getInt("copy_quota")) } } }.forEach { it.join() }
        assertEquals(7, given.get())
        assertEquals(1, a.get().getInt("copy_quota"))
    }

    @Test fun replayAlterationAndMissingProofRejected() {
        val a = origin()
        val b = Device()
        val sent = give(a, b)!!
        assertEquals(false, Device().custody().accept(JSONObject(sent.toString())))
        assertEquals(false, b.custody().accept(JSONObject(sent.toString()).put("bundle_id", "x")))
        assertEquals(false, b.custody().accept(a.get().apply { remove("delegation") }))
        assertEquals(true, b.custody().accept(sent))
    }

    @Test fun reconciliationFlagsDoubleSpend() {
        val a = origin()
        val before = a.disk.getValue("b")
        val b = Device()
        val c = Device()
        val toB = give(a, b)!!
        a.disk["b"] = before
        val toC = give(a, c)!!
        b.custody().accept(toB)
        b.disk["b"] = toB.toString()
        assertEquals(true, b.custody().reconcile("b", toC))
        assertEquals(1, b.get().getInt("copy_quota"))
        assertEquals(true, give(b, Device()) == null)
    }
}
