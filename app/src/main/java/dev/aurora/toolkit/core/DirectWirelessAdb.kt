package dev.aurora.toolkit.core

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.util.Date
import java.util.concurrent.TimeUnit
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/** Uses a private ADB identity independently of the on-device command-line daemon. */
internal class DirectWirelessAdb(context: Context) : AbsAdbConnectionManager() {
    private val identity: KeyStore.PrivateKeyEntry = loadIdentity(context)

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(12, TimeUnit.SECONDS)
    }

    override fun getPrivateKey(): PrivateKey = identity.privateKey
    override fun getCertificate(): Certificate = identity.certificate
    override fun getDeviceName(): String = "Toolkit"

    private fun loadIdentity(context: Context): KeyStore.PrivateKeyEntry {
        val file = AtomicFile(File(context.filesDir, "wireless-adb.p12"))
        val password = CharArray(0)
        val store = KeyStore.getInstance("PKCS12")
        try {
            file.openRead().use { store.load(it, password) }
        } catch (_: java.io.FileNotFoundException) {
            store.load(null, password)
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val subject = X500Name("CN=Toolkit wireless debugging")
            val now = System.currentTimeMillis()
            val builder = JcaX509v3CertificateBuilder(subject,
                BigInteger(128, SecureRandom()).add(BigInteger.ONE),
                Date(now - TimeUnit.DAYS.toMillis(1)),
                Date(now + TimeUnit.DAYS.toMillis(3650)), subject, pair.public)
            val signed = builder.build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
            val certificate = CertificateFactory.getInstance("X.509")
                .generateCertificate(signed.encoded.inputStream())
            store.setKeyEntry("toolkit", pair.private, password, arrayOf(certificate))
            val output = file.startWrite()
            try {
                store.store(output, password)
                file.finishWrite(output)
            } catch (failure: Exception) {
                file.failWrite(output)
                throw failure
            }
        }
        return store.getEntry("toolkit", KeyStore.PasswordProtection(password)) as KeyStore.PrivateKeyEntry
    }
}
