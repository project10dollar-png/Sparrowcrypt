package com.sparrowcrypt.app

import android.content.Context
import android.net.Uri
import org.web3j.crypto.Credentials
import org.web3j.crypto.WalletUtils
import org.web3j.crypto.MnemonicUtils
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID

data class CreatedWallet(val address: String, val mnemonic: String, val fileName: String)

object LocalWallet {
    private const val PREFS = "sparrowcrypt_wallet"
    private const val FILE_KEY = "keystore_file"
    private const val ADDRESS_KEY = "address"

    private fun saveReference(context: Context, fileName: String, address: String): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(FILE_KEY, fileName)
            .putString(ADDRESS_KEY, address)
            .commit()
    }

    private fun walletDirectory(context: Context): File {
        val directory = File(context.filesDir, "wallet")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Folder wallet tidak dapat dibuat.")
        }
        if (!directory.isDirectory || !directory.canWrite()) {
            throw IOException("Penyimpanan privat wallet tidak dapat ditulis.")
        }
        return directory
    }

    /**
     * Creates a BIP-39 wallet using 128 bits of SecureRandom entropy and a
     * light-scrypt Web3 keystore. The light KDF is intentional for Android
     * devices with limited memory; the keystore remains password-encrypted.
     */
    fun create(context: Context, password: String): CreatedWallet {
        require(password.length >= 10) { "Gunakan kata sandi minimal 10 karakter." }

        val directory = walletDirectory(context)
        val entropy = ByteArray(16) // BIP-39: 128-bit entropy => 12 words
        var createdFile: File? = null

        try {
            SecureRandom().nextBytes(entropy)
            val mnemonic = MnemonicUtils.generateMnemonic(entropy)
            val credentials = WalletUtils.loadBip39Credentials(password, mnemonic)

            // false selects Web3j's light-scrypt parameters, avoiding the
            // very large memory allocation associated with full scrypt.
            val fileName = WalletUtils.generateWalletFile(
                password,
                credentials.ecKeyPair,
                directory,
                false
            )
            val keystore = File(directory, fileName)
            createdFile = keystore

            if (!keystore.isFile || keystore.length() <= 0L) {
                throw IOException("Keystore tidak berhasil ditulis ke penyimpanan privat.")
            }

            if (!saveReference(context, fileName, credentials.address)) {
                throw IOException("Wallet dibuat, tetapi referensi lokal gagal disimpan.")
            }

            return CreatedWallet(credentials.address, mnemonic, fileName)
        } catch (e: Exception) {
            createdFile?.delete()
            throw e
        } finally {
            entropy.fill(0)
        }
    }

    fun importMnemonic(context: Context, password: String, phrase: String): CreatedWallet {
        require(password.length >= 10) { "Kata sandi minimal 10 karakter." }
        val normalized = phrase.trim().lowercase().split(Regex("\\s+")).joinToString(" ")
        require(normalized.split(" ").size in listOf(12, 15, 18, 21, 24)) {
            "Recovery phrase harus berisi 12, 15, 18, 21, atau 24 kata."
        }
        require(MnemonicUtils.validateMnemonic(normalized)) {
            "Recovery phrase tidak valid atau checksum BIP-39 tidak cocok."
        }
        val directory = walletDirectory(context)
        var createdFile: File? = null
        try {
            val credentials = WalletUtils.loadBip39Credentials(password, normalized)
            val fileName = WalletUtils.generateWalletFile(password, credentials.ecKeyPair, directory, false)
            val keystore = File(directory, fileName)
            createdFile = keystore
            require(keystore.isFile && keystore.length() > 0L) {
                "Keystore hasil import tidak berhasil disimpan."
            }
            if (!saveReference(context, fileName, credentials.address)) {
                throw IOException("Wallet tervalidasi, tetapi referensi wallet aktif gagal disimpan.")
            }
            return CreatedWallet(credentials.address, normalized, fileName)
        } catch (e: Exception) {
            createdFile?.delete()
            throw e
        }
    }

    fun importEncryptedKeystore(context: Context, password: String, source: Uri): String {
        require(password.isNotBlank()) { "Masukkan kata sandi keystore." }
        val temporary = File(context.cacheDir, "keystore-import-${UUID.randomUUID()}.json")
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("File keystore tidak dapat dibaca.")
            require(temporary.length() in 1..(2L * 1024L * 1024L)) { "Ukuran file keystore tidak valid." }
            val credentials = WalletUtils.loadCredentials(password, temporary.absolutePath)
            val targetName = "imported-${UUID.randomUUID()}.json"
            val target = File(walletDirectory(context), targetName)
            try {
                temporary.copyTo(target, overwrite = false)
                require(target.isFile && target.length() > 0L) {
                    "File keystore gagal disalin ke penyimpanan privat."
                }
                if (!saveReference(context, target.name, credentials.address)) {
                    throw IOException("Keystore valid, tetapi referensi wallet aktif gagal disimpan.")
                }
                return credentials.address
            } catch (e: Exception) {
                target.delete()
                throw e
            }
        } finally {
            temporary.delete()
        }
    }

    fun address(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ADDRESS_KEY, null)

    fun exportEncryptedKeystore(context: Context, destination: Uri) {
        val file = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(FILE_KEY, null)
            ?: throw IllegalStateException("Wallet belum dibuat.")
        val source = File(walletDirectory(context), file)
        require(source.exists() && source.length() > 0) { "File keystore tidak ditemukan." }
        context.contentResolver.openOutputStream(destination, "w")?.use { output ->
            source.inputStream().use { input -> input.copyTo(output) }
        } ?: throw IllegalStateException("Tidak dapat membuka lokasi backup.")
    }

    fun unlock(context: Context, password: String): Credentials {
        val file = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(FILE_KEY, null)
            ?: throw IllegalStateException("Wallet belum dibuat.")
        return WalletUtils.loadCredentials(password, File(walletDirectory(context), file).absolutePath)
    }
}
