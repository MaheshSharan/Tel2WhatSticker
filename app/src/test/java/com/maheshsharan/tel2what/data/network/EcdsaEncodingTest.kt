package com.maheshsharan.tel2what.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec

class EcdsaEncodingTest {

    @Test
    fun `derToP1363 produces exact 64-byte raw r and s verifiable by P1363`() {
        val kpg = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }
        val kp = kpg.generateKeyPair()
        val payload = "GET\n/v1/pack/Animals\n1700000000000\nnonce123456789012".toByteArray()

        repeat(20) {
            val der = Signature.getInstance("SHA256withECDSA").run {
                initSign(kp.private)
                update(payload)
                sign()
            }
            val p1363 = EcdsaEncoding.derToP1363(der)
            assertEquals(64, p1363.size)

            val verified = Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initVerify(kp.public)
                update(payload)
                verify(p1363)
            }
            assertTrue("Signature $it should verify as P1363", verified)
        }
    }
}
