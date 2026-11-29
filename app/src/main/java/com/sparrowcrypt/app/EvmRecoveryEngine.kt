package com.sparrowcrypt.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.web3j.crypto.RawTransaction
import org.web3j.crypto.TransactionEncoder
import java.math.BigInteger
import kotlinx.coroutines.delay

data class EligibilityResult(val success: Boolean, val returnData: String, val explanation: String)
data class TxSimulation(
    val gasLimit: BigInteger,
    val gasPrice: BigInteger,
    val estimatedFeeWei: BigInteger,
    val callResult: String,
    val from: String,
    val to: String,
    val valueWei: String,
    val calldata: String,
    val chainId: Long
)
data class TxReceipt(val transactionHash: String)
data class TxReceiptStatus(val status: String, val blockNumber: String? = null)

object EvmRecoveryEngine {
    val claimTemplates = listOf(
        "claim()",
        "claim(uint256)",
        "claim(address)",
        "claim(address,uint256)",
        "redeem(uint256)",
        "Merkle Distributor: claim(uint256,address,uint256,bytes32[])"
    )

    private fun hex(value: BigInteger) = "0x" + value.toString(16)
    private fun cleanHex(value: String): String {
        val v = value.trim().removePrefix("0x")
        require(v.matches(Regex("([0-9a-fA-F]{2})*"))) { "Calldata harus berupa byte hex (0x...)." }
        return "0x" + v
    }
    private fun address(value: String) = value.matches(Regex("^0x[a-fA-F0-9]{40}$"))
    private fun word(value: BigInteger): String {
        require(value.signum() >= 0 && value.bitLength() <= 256) { "Argumen uint256 tidak valid." }
        return value.toString(16).padStart(64, '0')
    }
    private fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun selector(signature: String): String =
        bytesToHex(Keccak.Digest256().digest(signature.toByteArray(Charsets.UTF_8)).copyOfRange(0, 4))

    fun buildClaimCalldata(template: String, arguments: String, walletAddress: String): String {
        val args = arguments.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val call = when (template) {
            "claim()" -> selector("claim()")
            "claim(uint256)" -> selector("claim(uint256)") + word(args.getOrNull(0)?.toBigIntegerOrNull()
                ?: throw IllegalArgumentException("Masukkan satu argumen angka uint256."))
            "claim(address)" -> {
                val account = args.getOrNull(0)?.ifBlank { walletAddress } ?: walletAddress
                require(address(account)) { "Alamat akun tidak valid." }
                selector("claim(address)") + account.removePrefix("0x").lowercase().padStart(64, '0')
            }
            "claim(address,uint256)" -> {
                val account = args.getOrNull(0) ?: walletAddress
                require(address(account)) { "Masukkan alamat akun yang valid." }
                val amount = args.getOrNull(1)?.toBigIntegerOrNull()
                    ?: throw IllegalArgumentException("Masukkan amount uint256.")
                selector("claim(address,uint256)") + account.removePrefix("0x").lowercase().padStart(64, '0') + word(amount)
            }
            "redeem(uint256)" -> selector("redeem(uint256)") + word(args.getOrNull(0)?.toBigIntegerOrNull()
                ?: throw IllegalArgumentException("Masukkan satu argumen angka uint256."))
            "Merkle Distributor: claim(uint256,address,uint256,bytes32[])" -> {
                require(args.size == 4) { "Isi index, address, amount, dan daftar proof dipisahkan koma." }
                val index = args[0].toBigIntegerOrNull() ?: throw IllegalArgumentException("Index tidak valid.")
                val account = args[1]
                require(address(account)) { "Alamat akun tidak valid." }
                val amount = args[2].toBigIntegerOrNull() ?: throw IllegalArgumentException("Amount tidak valid.")
                val proofs = if (args[3].isBlank() || args[3] == "-") emptyList() else args[3].split(";").map { it.trim() }
                require(proofs.size <= 64 && proofs.all { it.matches(Regex("^(0x)?[0-9a-fA-F]{64}$")) }) {
                    "Setiap proof harus berupa 32-byte hex, dipisahkan titik koma."
                }
                val offset = BigInteger.valueOf(128)
                selector("claim(uint256,address,uint256,bytes32[])") +
                    word(index) + account.removePrefix("0x").lowercase().padStart(64, '0') +
                    word(amount) + word(offset) + word(BigInteger.valueOf(proofs.size.toLong())) +
                    proofs.joinToString("") { it.removePrefix("0x").lowercase() }
            }
            else -> throw IllegalArgumentException("Template claim tidak dikenal.")
        }
        return "0x" + call
    }

    /**
     * Verifies the Uniswap MerkleDistributor packed leaf format:
     * keccak256(abi.encodePacked(index, account, amount)), then sorted-pair hashing.
     * Other projects often use a different leaf encoding and must not use this verifier.
     */
    fun verifyUniswapMerkleProof(
        index: BigInteger,
        account: String,
        amount: BigInteger,
        proof: List<String>,
        merkleRoot: String
    ): Boolean {
        require(address(account)) { "Alamat wallet tidak valid." }
        require(index.signum() >= 0 && index.bitLength() <= 256) { "Index uint256 tidak valid." }
        require(amount.signum() >= 0 && amount.bitLength() <= 256) { "Amount uint256 tidak valid." }
        require(proof.size <= 64 && proof.all { it.matches(Regex("^(0x)?[0-9a-fA-F]{64}$")) }) {
            "Proof harus berupa daftar hash 32-byte hex."
        }
        require(merkleRoot.matches(Regex("^(0x)?[0-9a-fA-F]{64}$"))) { "Merkle root harus 32-byte hex." }

        val packedLeaf = word(index) + account.removePrefix("0x").lowercase() + word(amount)
        var node = Keccak.Digest256().digest(hexToBytes(packedLeaf))
        proof.forEach { siblingHex ->
            val sibling = hexToBytes(siblingHex.removePrefix("0x"))
            val left = if (compareBytes(node, sibling) <= 0) node else sibling
            val right = if (left === node) sibling else node
            node = Keccak.Digest256().digest(left + right)
        }
        return bytesToHex(node).equals(merkleRoot.removePrefix("0x"), true)
    }

    private fun hexToBytes(value: String): ByteArray =
        ByteArray(value.length / 2) { i -> value.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        for (i in a.indices) {
            val diff = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff)
            if (diff != 0) return diff
        }
        return 0
    }

    suspend fun detectCommonClaimFunctions(chain: ChainConfig, contract: String): List<String> {
        require(address(contract)) { "Alamat kontrak tidak valid." }
        val bytecode = EvmScanner.rpcCall(chain, "eth_getCode", JSONArray().put(contract).put("latest"))
            .removePrefix("0x").lowercase()
        if (bytecode.isBlank()) return emptyList()
        val signatures = listOf(
            "claim()", "claim(uint256)", "claim(address)", "claim(address,uint256)",
            "claimAll()", "redeem(uint256)", "claim(uint256,address,uint256,bytes32[])"
        )
        return signatures.filter { signature ->
            bytecode.contains(selector(signature).lowercase())
        }
    }

    suspend fun checkEligibility(chain: ChainConfig, contract: String, from: String, calldata: String): EligibilityResult {
        require(address(contract) && address(from)) { "Alamat kontrak atau wallet tidak valid." }
        val data = cleanHex(calldata)
        return try {
            val result = EvmScanner.rpcCall(chain, "eth_call", JSONArray()
                .put(JSONObject().put("to", contract).put("from", from).put("data", data)).put("latest"))
            EligibilityResult(true, result,
                "eth_call berhasil. Ini hanya hasil eksekusi baca; bukan bukti hak klaim, kepemilikan, atau saldo yang dapat dijual.")
        } catch (e: Exception) {
            EligibilityResult(false, "", e.message ?: "Kontrak menolak panggilan.")
        }
    }

    suspend fun simulate(chain: ChainConfig, from: String, to: String, valueWei: String, calldata: String): TxSimulation {
        require(address(from) && address(to)) { "Alamat wallet atau tujuan tidak valid." }
        val value = valueWei.toBigIntegerOrNull() ?: throw IllegalArgumentException("Nilai harus berupa angka wei.")
        require(value.signum() >= 0) { "Nilai transaksi tidak boleh negatif." }
        val data = cleanHex(calldata)
        val tx = JSONObject().put("from", from).put("to", to).put("value", hex(value)).put("data", data)
        val call = EvmScanner.rpcCall(chain, "eth_call", JSONArray().put(tx).put("latest"))
        val gas = BigInteger(EvmScanner.rpcCall(chain, "eth_estimateGas", JSONArray().put(tx)).removePrefix("0x"), 16)
        val price = BigInteger(EvmScanner.rpcCall(chain, "eth_gasPrice", JSONArray()).removePrefix("0x"), 16)
        val safeGas = gas.multiply(BigInteger.valueOf(120)).divide(BigInteger.valueOf(100))
        val balance = BigInteger(EvmScanner.rpcCall(chain, "eth_getBalance", JSONArray().put(from).put("latest")).removePrefix("0x"), 16)
        val fee = safeGas.multiply(price)
        if (balance < value + fee) throw IllegalStateException("Saldo native tidak cukup. Dibutuhkan setidaknya ${value + fee} wei termasuk estimasi gas.")
        return TxSimulation(safeGas, price, fee, call, from.lowercase(), to.lowercase(), value.toString(), data, chain.chainId)
    }

    suspend fun signAndBroadcast(
        chain: ChainConfig,
        context: Context,
        password: String,
        to: String,
        valueWei: String,
        calldata: String,
        simulation: TxSimulation
    ): TxReceipt {
        val credentials = LocalWallet.unlock(context, password)
        require(simulation.chainId == chain.chainId &&
            simulation.from.equals(credentials.address, true) &&
            simulation.to.equals(to, true) &&
            simulation.valueWei == (valueWei.toBigIntegerOrNull()?.toString() ?: "") &&
            simulation.calldata.equals(cleanHex(calldata), true)) {
            "Data transaksi berubah setelah simulasi. Simulasikan ulang sebelum signing."
        }
        // Re-run preflight immediately before signing; state and gas may have changed.
        val fresh = simulate(chain, credentials.address, to, valueWei, calldata)
        val nonce = BigInteger(EvmScanner.rpcCall(chain, "eth_getTransactionCount",
            JSONArray().put(credentials.address).put("pending")).removePrefix("0x"), 16)
        val rawTx = RawTransaction.createTransaction(
            nonce, fresh.gasPrice, fresh.gasLimit, to, valueWei.toBigInteger(), cleanHex(calldata)
        )
        val signed = TransactionEncoder.signMessage(rawTx, chain.chainId, credentials)
        val raw = "0x" + bytesToHex(signed)
        val hash = EvmScanner.rpcCall(chain, "eth_sendRawTransaction", JSONArray().put(raw))
        return TxReceipt(hash)
    }

    suspend fun receiptStatus(chain: ChainConfig, hash: String): TxReceiptStatus? {
        val result = EvmScanner.rpcCall(chain, "eth_getTransactionReceipt", JSONArray().put(hash))
        if (result == "null") return null
        val json = JSONObject(result)
        val status = json.optString("status", "unknown")
        return TxReceiptStatus(if (status == "0x1") "SUCCESS" else if (status == "0x0") "REVERTED" else "UNKNOWN",
            json.optString("blockNumber").takeIf { it.isNotBlank() })
    }

    suspend fun waitForReceipt(chain: ChainConfig, hash: String, attempts: Int = 30, onStatus: (String) -> Unit): TxReceiptStatus? {
        repeat(attempts) {
            val receipt = runCatching { receiptStatus(chain, hash) }.getOrNull()
            if (receipt != null) return receipt
            onStatus("Menunggu konfirmasi jaringan… (${it + 1}/$attempts)")
            delay(2_000)
        }
        return null
    }
}
