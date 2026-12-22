package id.botolarus.app

import id.botolarus.app.core.Delegation
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DelegationTest {
    private val keys = HashMap<String, KeyPair>()
    private fun key(n: String) = keys.getOrPut(n) { KeyPairGenerator.getInstance("Ed25519").generateKeyPair() }
    private fun sign(n: String): (ByteArray) -> ByteArray = { m ->
        Signature.getInstance("Ed25519").run { initSign(key(n).private); update(m); sign() }
    }
    private fun give(c: List<Delegation.Record>, from: String, to: String, step: Int = 1, id: String = "b1") =
        Delegation.append(c, id, from, to, step, sign(from))
    private fun verify(c: List<Delegation.Record>, receiver: String, id: String = "b1") =
        Delegation.verify(c, id, "A", receiver) { m, s, k ->
            Signature.getInstance("Ed25519").run { initVerify(key(k).public); update(m); verify(s) }
        }

    @Test fun halvesQuota() {
        val ab = give(emptyList(), "A", "B")
        val bc = give(ab, "B", "C")
        assertEquals(4, verify(ab, "B"))
        assertEquals(2, verify(bc, "C"))
        assertEquals(1, verify(give(bc, "C", "D"), "D"))
    }

    @Test fun rejectsReplayToOtherDeviceOrBundle() {
        val ab = give(emptyList(), "A", "B")
        assertNull(verify(ab, "C"))
        assertNull(verify(ab, "B", "b2"))
    }

    @Test fun rejectsForgeryAndInflation() {
        val ab = give(emptyList(), "A", "B")
        val bc = give(ab, "B", "C")
        assertNull(verify(listOf(bc[1]), "C"))
        val forged = Delegation.Record("A", "C", 1, sign("C")(Delegation.message("b1", ByteArray(0), "A", "C", 1)))
        assertNull(verify(listOf(forged), "C"))
        assertNull(verify(give(bc, "C", "B"), "B"))
    }

    @Test fun rejectsAlteredStep() {
        val r = give(emptyList(), "A", "B", 2)[0]
        assertNull(verify(listOf(Delegation.Record(r.from, r.to, 1, r.signature)), "B"))
    }

    @Test fun honestHoldersTotalExactlyEight() {
        fun total(chain: List<Delegation.Record>, holder: String, granted: Int): Int {
            var sum = 0
            var n = 0
            while (Delegation.remaining(granted, n) > 1) {
                n++
                val child = "$holder$n"
                val next = give(chain, holder, child, n)
                sum += total(next, child, verify(next, child)!!)
            }
            return sum + Delegation.remaining(granted, n)
        }
        assertEquals(8, total(emptyList(), "A", 8))
    }

    @Test fun detectsDoubleDelegation() {
        assertEquals(true, Delegation.conflicts(give(emptyList(), "A", "B"), give(emptyList(), "A", "C")))
        assertEquals(false, Delegation.conflicts(give(emptyList(), "A", "B"), give(emptyList(), "A", "C", 2)))
    }
}
