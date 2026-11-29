package com.sparrowcrypt.app

import android.content.Context
import org.web3j.crypto.Bip39Wallet
import org.web3j.crypto.Credentials
import org.web3j.crypto.WalletUtils
import java.io.File
import android.net.Uri

data class CreatedWallet(val address: String, val mnemonic: String, val fileName: String)

object LocalWallet {
    private const val PREFS = "sparrowcrypt_wallet"
    private const val FILE_KEY = "keystore_file"
    private const val ADDRESS_KEY = "address"

    fun create(context: Context, password: String): CreatedWallet {
        require(password.length >= 10) { "Gunakan kata sandi minimal 10 karakter." }
        val directory = File(context.filesDir, "wallet").apply { mkdirs() }
        val wallet: Bip39Wallet = WalletUtils.generateBip39Wallet(password, directory)
        val credentials: Credentials = WalletUtils.loadBip39Credentials(password, wallet.mnemonic)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(FILE_KEY, wallet.filename)
            .putString(ADDRESS_KEY, credentials.address)
            .apply()
        return CreatedWallet(credentials.address, wallet.mnemonic, wallet.filename)
    }

    fun address(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ADDRESS_KEY, null)

    fun exportEncryptedKeystore(context: Context, destination: Uri) {
        val file = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(FILE_KEY, null)
            ?: throw IllegalStateException("Wallet belum dibuat.")
        val source = File(context.filesDir, "wallet/$file")
        require(source.exists() && source.length() > 0) { "File keystore tidak ditemukan." }
        context.contentResolver.openOutputStream(destination, "w")?.use { output ->
            source.inputStream().use { input -> input.copyTo(output) }
        } ?: throw IllegalStateException("Tidak dapat membuka lokasi backup.")
    }

    fun unlock(context: Context, password: String): Credentials {
        val file = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(FILE_KEY, null)
            ?: throw IllegalStateException("Wallet belum dibuat.")
        return WalletUtils.loadCredentials(password, File(context.filesDir, "wallet/$file").absolutePath)
    }
}
