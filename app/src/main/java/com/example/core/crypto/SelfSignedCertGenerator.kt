package com.example.core.crypto

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-Kotlin DER X.509v3 self-signed certificate generator using ECDSA (SHA256withECDSA).
 * Compatible with Android 7.0 (API 24) through Android 17 without extra crypto dependencies.
 */
object SelfSignedCertGenerator {

    // OIDs
    private val OID_ECDSA_WITH_SHA256 = intArrayOf(1, 2, 840, 10045, 4, 3, 2)
    private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)
    private val OID_BASIC_CONSTRAINTS = intArrayOf(2, 5, 29, 19)
    private val OID_KEY_USAGE = intArrayOf(2, 5, 29, 15)

    fun generate(
        keyPair: KeyPair,
        commonName: String,
        serialNumber: BigInteger,
        validityYears: Int = 5
    ): X509Certificate {
        val now = Date()
        val notAfter = Date(now.time + validityYears.toLong() * 365L * 24L * 60L * 60L * 1000L)

        val algorithmId = encodeSequence(encodeOid(OID_ECDSA_WITH_SHA256))
        val name = encodeName(commonName.take(64).ifBlank { "WhatLocal" })
        val validity = encodeSequence(
            encodeGeneralizedTime(now),
            encodeGeneralizedTime(notAfter)
        )
        val spki = keyPair.public.encoded

        // Extensions: basicConstraints (CA:FALSE), keyUsage (digitalSignature, keyEncipherment)
        val basicConstraintsExt = encodeExtension(
            oid = OID_BASIC_CONSTRAINTS,
            critical = false,
            value = encodeSequence()
        )
        val keyUsageBits = byteArrayOf(0x03, 0x02, 0x05, 0xA0.toByte()) // digitalSignature + keyEncipherment
        val keyUsageExt = encodeExtension(
            oid = OID_KEY_USAGE,
            critical = false,
            value = keyUsageBits
        )
        val extensions = encodeContextSpecific(3, encodeSequence(basicConstraintsExt, keyUsageExt))

        val tbsCertificate = encodeSequence(
            encodeContextSpecific(0, encodeInteger(BigInteger.valueOf(2))), // v3
            encodeInteger(serialNumber.abs().max(BigInteger.ONE)),
            algorithmId,
            name, // issuer
            validity,
            name, // subject
            spki,
            extensions
        )

        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCertificate)
        val signatureBytes = signer.sign()

        val certDer = encodeSequence(
            tbsCertificate,
            algorithmId,
            encodeBitString(signatureBytes)
        )

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(certDer.inputStream()) as X509Certificate
    }

    private fun encodeName(commonName: String): ByteArray {
        val attr = encodeSequence(
            encodeOid(OID_COMMON_NAME),
            encodeUtf8String(commonName)
        )
        val rdn = encodeTag(0x31, attr)
        return encodeSequence(rdn)
    }

    private fun encodeExtension(oid: IntArray, critical: Boolean, value: ByteArray): ByteArray {
        val parts = mutableListOf(encodeOid(oid))
        if (critical) parts.add(byteArrayOf(0x01, 0x01, 0xFF.toByte()))
        parts.add(encodeOctetString(value))
        return encodeSequence(*parts.toTypedArray())
    }

    private fun encodeSequence(vararg elements: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        elements.forEach { out.write(it) }
        return encodeTag(0x30, out.toByteArray())
    }

    private fun encodeContextSpecific(tagNumber: Int, content: ByteArray): ByteArray {
        return encodeTag(0xA0 or tagNumber, content)
    }

    private fun encodeInteger(value: BigInteger): ByteArray {
        return encodeTag(0x02, value.toByteArray())
    }

    private fun encodeBitString(bytes: ByteArray): ByteArray {
        val body = ByteArray(bytes.size + 1)
        body[0] = 0x00 // zero unused bits
        System.arraycopy(bytes, 0, body, 1, bytes.size)
        return encodeTag(0x03, body)
    }

    private fun encodeOctetString(bytes: ByteArray): ByteArray {
        return encodeTag(0x04, bytes)
    }

    private fun encodeUtf8String(value: String): ByteArray {
        return encodeTag(0x0C, value.toByteArray(Charsets.UTF_8))
    }

    private fun encodeGeneralizedTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return encodeTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun encodeOid(oid: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(oid[0] * 40 + oid[1])
        for (i in 2 until oid.size) {
            encodeSubId(out, oid[i])
        }
        return encodeTag(0x06, out.toByteArray())
    }

    private fun encodeSubId(out: ByteArrayOutputStream, value: Int) {
        if (value < 128) {
            out.write(value)
            return
        }
        val stack = IntArray(5)
        var n = value
        var idx = 0
        while (n > 0) {
            stack[idx++] = n and 0x7F
            n = n ushr 7
        }
        for (i in idx - 1 downTo 1) {
            out.write(stack[i] or 0x80)
        }
        out.write(stack[0])
    }

    private fun encodeTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        encodeLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    private fun encodeLength(out: ByteArrayOutputStream, length: Int) {
        if (length < 128) {
            out.write(length)
        } else {
            val bytes = mutableListOf<Int>()
            var n = length
            while (n > 0) {
                bytes.add(0, n and 0xFF)
                n = n ushr 8
            }
            out.write(0x80 or bytes.size)
            bytes.forEach { out.write(it) }
        }
    }
}
