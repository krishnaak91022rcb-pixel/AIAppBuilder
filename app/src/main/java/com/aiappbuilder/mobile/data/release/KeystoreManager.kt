package com.aiappbuilder.mobile.data.release

import com.aiappbuilder.mobile.data.security.KeyValueStore
import com.aiappbuilder.mobile.data.security.SecretCipher
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date
import java.util.UUID

data class KeystoreInfo(val id: String, val name: String, val alias: String, val sha256: String, val createdAtMillis: Long)

/**
 * Signing keystores (PKCS12) kept in app-private storage. A keystore is NEVER replaced or overwritten: creating or
 * importing with an existing name fails. Passwords are only kept (encrypted with the Android Keystore) when the caller
 * asks for it, and are never logged. For PKCS12 the key password equals the store password.
 */
class KeystoreManager(
    private val dir: File,
    private val cipher: SecretCipher,
    private val store: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val index = File(dir, "index.json")

    fun list(): List<KeystoreInfo> {
        if (!index.isFile) return emptyList()
        return try {
            val a = JSONArray(index.readText(Charsets.UTF_8))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> KeystoreInfo(o.getString("id"), o.getString("name"), o.getString("alias"), o.getString("sha256"), o.optLong("created")) } }
        } catch (e: Exception) { emptyList() }
    }

    fun create(name: String, alias: String, password: CharArray, commonName: String, validityYears: Int = 25, rememberPassword: Boolean = false): KeystoreInfo {
        checkNew(name, alias, password)
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, SecureRandom()) }.generateKeyPair()
        val subject = X500Name("CN=" + commonName.replace(Regex("[,=+<>#;\"\\\\]"), " ").trim().ifEmpty { "Android" })
        val now = clock()
        val builder = JcaX509v3CertificateBuilder(subject, BigInteger.valueOf(now), Date(now - 60_000), Date(now + validityYears.coerceIn(1, 50) * 365L * 24 * 3600 * 1000), subject, kp.public)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(JcaContentSignerBuilder("SHA256withRSA").build(kp.private)))
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry(alias, kp.private, password, arrayOf(cert)) }
        val bytes = java.io.ByteArrayOutputStream().also { ks.store(it, password) }.toByteArray()
        return save(name, alias, bytes, cert, password, rememberPassword)
    }

    /** Imports an existing PKCS12 keystore after proving that the password and alias are right. */
    fun import(name: String, data: ByteArray, password: CharArray, alias: String? = null, rememberPassword: Boolean = false): KeystoreInfo {
        require(name.isNotBlank()) { "Name is empty" }
        if (list().any { it.name == name }) throw IllegalArgumentException("A keystore with this name already exists. It is never replaced.")
        val ks = try { KeyStore.getInstance("PKCS12").apply { load(ByteArrayInputStream(data), password) } }
        catch (e: Exception) { throw IllegalArgumentException("Cannot open the keystore: wrong password or not a PKCS12 file (convert JKS with keytool -importkeystore).") }
        val chosen = alias ?: ks.aliases().toList().firstOrNull { ks.isKeyEntry(it) } ?: throw IllegalArgumentException("The keystore has no key entry.")
        if (!ks.isKeyEntry(chosen)) throw IllegalArgumentException("Alias '$chosen' is not a key entry.")
        try { ks.getKey(chosen, password) ?: throw IllegalArgumentException("Key not found") } catch (e: IllegalArgumentException) { throw e } catch (e: Exception) { throw IllegalArgumentException("The key password differs from the store password; PKCS12 keys must use the same password.") }
        val cert = ks.getCertificate(chosen) as? X509Certificate ?: throw IllegalArgumentException("No certificate for the alias.")
        return save(name, chosen, data, cert, password, rememberPassword)
    }

    /** Opens the keystore with [password]; returns its info or throws. */
    fun verify(id: String, password: CharArray): KeystoreInfo {
        val info = list().firstOrNull { it.id == id } ?: throw IllegalArgumentException("Keystore not found")
        val ks = KeyStore.getInstance("PKCS12").apply { File(dir, "$id.p12").inputStream().use { load(it, password) } }
        ks.getKey(info.alias, password) ?: throw IllegalArgumentException("Key not found")
        return info
    }

    /** Base64 text for the KEYSTORE_BASE64 GitHub secret. Handle it like a password. */
    fun base64ForSecret(id: String): String {
        require(list().any { it.id == id }) { "Keystore not found" }
        return Base64.getEncoder().encodeToString(File(dir, "$id.p12").readBytes())
    }

    fun rememberedPassword(id: String): CharArray? = store.getString("ks_pw_$id")?.let {
        try { String(cipher.decrypt(Base64.getDecoder().decode(it)), Charsets.UTF_8).toCharArray() } catch (e: Exception) { null }
    }

    /** Only called after an explicit user confirmation. */
    fun delete(id: String) {
        val rest = list().filter { it.id != id }
        writeIndex(rest)
        File(dir, "$id.p12").delete(); store.remove("ks_pw_$id")
    }

    private fun checkNew(name: String, alias: String, password: CharArray) {
        require(name.isNotBlank() && name.length <= 60) { "Invalid name" }
        require(Regex("[A-Za-z0-9._-]{1,40}").matches(alias)) { "Alias may contain letters, digits, dot, dash, underscore" }
        require(password.size >= 8) { "Password must have at least 8 characters" }
        if (list().any { it.name == name }) throw IllegalArgumentException("A keystore with this name already exists. It is never replaced.")
    }

    private fun save(name: String, alias: String, bytes: ByteArray, cert: X509Certificate, password: CharArray, remember: Boolean): KeystoreInfo {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create the keystore folder")
        val id = UUID.randomUUID().toString()
        val file = File(dir, "$id.p12")
        file.writeBytes(bytes)
        val info = KeystoreInfo(id, name, alias, fingerprint(cert), clock())
        writeIndex(list() + info)
        if (remember) store.putString("ks_pw_$id", Base64.getEncoder().encodeToString(cipher.encrypt(String(password).toByteArray(Charsets.UTF_8))))
        return info
    }

    private fun writeIndex(items: List<KeystoreInfo>) {
        val a = JSONArray(); items.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("alias", it.alias).put("sha256", it.sha256).put("created", it.createdAtMillis)) }
        val tmp = File(dir, "index.json.tmp"); tmp.writeText(a.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(index)) { tmp.copyTo(index, true); tmp.delete() }
    }

    companion object {
        fun fingerprint(cert: X509Certificate) = sha256Hex(cert.encoded)
        fun sha256Hex(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString(":") { "%02X".format(it) }
    }
}
