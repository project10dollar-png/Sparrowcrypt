package com.sparrowcrypt.app

import android.content.Context
import android.net.Uri
import org.web3j.crypto.Bip39Wallet
import org.web3j.crypto.Credentials
import org.web3j.crypto.WalletUtils
import org.web3j.crypto.MnemonicUtils
import java.io.File
import java.util.UUID

data class CreatedWallet(val address: String, val mnemonic: String, val fileName: String)

object LocalWallet {
    private const val PREFS = "sparrowcrypt_wallet"
    private const val FILE_KEY = "keystore_file"
    private const val ADDRESS_KEY = "address"

    private fun saveReference(context: Context, fileName: String, address: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(FILE_KEY, fileName)
            .putString(ADDRESS_KEY, address)
            .apply()
    }

    private fun walletDirectory(context: Context) =
        File(context.filesDir, "wallet").apply { mkdirs() }

    fun create(context: Context, password: String): CreatedWallet {
        require(password.length >= 10) { "Gunakan kata sandi minimal 10 karakter." }
        val wallet: Bip39Wallet = WalletUtils.generateBip39Wallet(password, walletDirectory(context))
        val credentials = WalletUtils.loadBip39Credentials(password, wallet.mnemonic)
        saveReference(context, wallet.filename, credentials.address)
        return CreatedWallet(credentials.address, wallet.mnemonic, wallet.filename)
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
        val credentials = WalletUtils.loadBip39Credentials(password, normalized)
        val fileName = WalletUtils.generateWalletFile(password, credentials.ecKeyPair, walletDirectory(context), false)
        saveReference(context, fileName, credentials.address)
        return CreatedWallet(credentials.address, normalized, fileName)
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
            temporary.copyTo(target, overwrite = false)
            saveReference(context, target.name, credentials.address)
            return credentials.address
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
