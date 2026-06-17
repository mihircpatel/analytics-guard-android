package com.privacyvpn.core.proxy.tls

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.cert.X509CertificateHolder
import org.bouncycastle.cert.X509v3CertificateBuilder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.InputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.security.*
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.*

class TlsTerminator private constructor(
    private val keyManagerFactory: KeyManagerFactory,
    private val trustManagerFactory: TrustManagerFactory
) {

    private val sslContexts = ConcurrentHashMap<String, SSLContext>()
    private val serverSocketFactories = ConcurrentHashMap<String, SSLServerSocketFactory>()

    companion object {
        private const val CA_CN = "AnalyticsGuard Root CA"
        private const val CA_ALIAS = "ag_ca"
        private const val KEYSTORE_PASSWORD = "ag_keystore"
        private const val SIGNATURE_ALGORITHM = "SHA256WithRSAEncryption"
        private const val PROVIDER = "BC"
        private const val PROTOCOL = "TLSv1.3"
        private const val CERTIFICATE_VALIDITY_DAYS = 365L
        private const val KEY_SIZE = 2048

        private val isProviderRegistered = java.util.concurrent.atomic.AtomicBoolean(false)

        fun create(): TlsTerminator {
            if (isProviderRegistered.compareAndSet(false, true)) {
                Security.addProvider(BouncyCastleProvider())
            }

            try {
                val caKeyPair = generateKeyPair()
                val caCert = generateCACertificate(caKeyPair)

                val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                    load(null, KEYSTORE_PASSWORD.toCharArray())
                    setKeyEntry(CA_ALIAS, caKeyPair.private, KEYSTORE_PASSWORD.toCharArray(), arrayOf(caCert))
                    setCertificateEntry("ca_cert", caCert)
                }

                val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                    init(keyStore, KEYSTORE_PASSWORD.toCharArray())
                }

                val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                    init(keyStore as KeyStore)
                }

                return TlsTerminator(kmf, tmf)
            } catch (e: Exception) {
                throw TlsInitializationException("Failed to initialize TLS terminator", e)
            }
        }

        private fun generateKeyPair(): KeyPair {
            val keyGen = KeyPairGenerator.getInstance("RSA", PROVIDER)
            keyGen.initialize(KEY_SIZE, SecureRandom())
            return keyGen.generateKeyPair()
        }

        private fun generateCACertificate(keyPair: KeyPair): X509Certificate {
            val now = Date()
            val expiry = Date(now.time + TimeUnit.DAYS.toMillis(CERTIFICATE_VALIDITY_DAYS))
            val issuer = X500Name("CN=$CA_CN")
            val serial = BigInteger(System.currentTimeMillis().toString())

            val certBuilder = X509v3CertificateBuilder(
                issuer,
                serial,
                now,
                expiry,
                issuer,
                SubjectPublicKeyInfo.getInstance(keyPair.public.encoded)
            )

            val signer = JcaContentSignerBuilder(SIGNATURE_ALGORITHM)
                .setProvider(PROVIDER)
                .build(keyPair.private)

            val holder = certBuilder.build(signer)
            return JcaX509CertificateConverter()
                .setProvider(PROVIDER)
                .getCertificate(holder)
        }
    }

    fun terminateClient(clientSocket: Socket, hostname: String): SSLSocket {
        val sslContext = getOrCreateSSLContext(hostname)
        val sslFactory = sslContext.socketFactory

        val sslSocket = sslFactory.createSocket(
            clientSocket,
            clientSocket.inetAddress.hostAddress,
            clientSocket.port,
            true
        ) as SSLSocket

        sslSocket.useClientMode = false
        sslSocket.startHandshake()

        return sslSocket
    }

    fun getSSLContextForHost(hostname: String): SSLContext {
        return getOrCreateSSLContext(hostname)
    }

    private fun getOrCreateSSLContext(hostname: String): SSLContext {
        return sslContexts.getOrPut(hostname) {
            try {
                val hostKeyPair = generateKeyPair()
                val hostCert = generateHostCertificate(hostKeyPair, hostname)

                val hostKeyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                    load(null, KEYSTORE_PASSWORD.toCharArray())
                    setKeyEntry(
                        hostname,
                        hostKeyPair.private,
                        KEYSTORE_PASSWORD.toCharArray(),
                        arrayOf(hostCert)
                    )
                }

                val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                    init(hostKeyStore, KEYSTORE_PASSWORD.toCharArray())
                }

                SSLContext.getInstance(PROTOCOL).apply {
                    init(kmf.keyManagers, trustManagerFactory.trustManagers, SecureRandom())
                }
            } catch (e: Exception) {
                throw TlsInitializationException("Failed to create SSL context for $hostname", e)
            }
        }
    }

    private fun generateHostCertificate(keyPair: KeyPair, hostname: String): X509Certificate {
        val now = Date()
        val expiry = Date(now.time + TimeUnit.DAYS.toMillis(CERTIFICATE_VALIDITY_DAYS))
        val issuer = X500Name("CN=$CA_CN")
        val subject = X500Name("CN=$hostname, O=AnalyticsGuard")
        val serial = BigInteger(hostname.hashCode().toString() + System.currentTimeMillis())

        val certBuilder = X509v3CertificateBuilder(
            issuer,
            serial,
            now,
            expiry,
            subject,
            SubjectPublicKeyInfo.getInstance(keyPair.public.encoded)
        )

        val caKeyStore = KeyStore.getInstance(KeyStore.getDefaultType())
        caKeyStore.load(null, KEYSTORE_PASSWORD.toCharArray())

        val signer = JcaContentSignerBuilder(SIGNATURE_ALGORITHM)
            .setProvider(PROVIDER)
            .build(caKeyStore.getKey(CA_ALIAS, KEYSTORE_PASSWORD.toCharArray()) as PrivateKey)

        val holder = certBuilder.build(signer)
        return JcaX509CertificateConverter()
            .setProvider(PROVIDER)
            .getCertificate(holder)
    }

    fun getCaCertificate(): X509Certificate? {
        return try {
            val ks = KeyStore.getInstance(KeyStore.getDefaultType())
            ks.load(null, null)
            ks.getCertificate("ca_cert") as? X509Certificate
        } catch (_: Exception) {
            null
        }
    }
}

class TlsInitializationException(message: String, cause: Throwable) : Exception(message, cause)
