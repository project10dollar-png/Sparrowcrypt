package com.sparrowcrypt.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.util.concurrent.ConcurrentHashMap
import java.net.HttpURLConnection
import java.net.URL

data class ChainConfig(
    val name: String,
    val chainId: Long,
    val rpc: String,
    val nativeSymbol: String,
    val rpcFallbacks: List<String> = emptyList()
) {
    val rpcEndpoints: List<String> get() = (listOf(rpc) + rpcFallbacks).distinct()
}
data class TokenConfig(val chain: String, val name: String, val symbol: String, val address: String, val decimals: Int)
data class ScanItem(
    val chain: String, val name: String, val symbol: String, val contract: String,
    val balance: String, val rawBalance: String, val decimals: Int,
    val isNative: Boolean, val scannedAt: Long
)

object EvmScanner {
    private val validatedChainIds = ConcurrentHashMap<String, Long>()

    val chains = listOf(
        ChainConfig("Ethereum", 1, "https://ethereum-rpc.publicnode.com", "ETH",
            listOf("https://cloudflare-eth.com", "https://1rpc.io/eth")),
        ChainConfig("Base", 8453, "https://base-rpc.publicnode.com", "ETH",
            listOf("https://mainnet.base.org", "https://base.llamarpc.com")),
        ChainConfig("Polygon", 137, "https://polygon-bor-rpc.publicnode.com", "POL",
            listOf("https://polygon-rpc.com", "https://polygon.llamarpc.com")),
        ChainConfig("BNB Chain", 56, "https://bsc-rpc.publicnode.com", "BNB",
            listOf("https://bsc-dataseed.binance.org", "https://binance.llamarpc.com"))
    )

    private val tokens = listOf(
        TokenConfig("Ethereum", "USD Coin", "USDC", "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", 6),
        TokenConfig("Ethereum", "Wrapped Ether", "WETH", "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", 18),
        TokenConfig("Base", "USD Coin", "USDC", "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", 6),
        TokenConfig("Base", "Wrapped Ether", "WETH", "0x4200000000000000000000000000000000000006", 18),
        TokenConfig("Polygon", "USD Coin", "USDC", "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359", 6),
        TokenConfig("Polygon", "Wrapped POL", "WPOL", "0x0d500B1d8E8eF31E21C99d1Db9A6444d3ADf1270", 18),
        TokenConfig("BNB Chain", "Tether USD", "USDT", "0x55d398326f99059fF775485246999027B3197955", 18),
        TokenConfig("BNB Chain", "Wrapped BNB", "WBNB", "0xbb4CdB9CBd36B01bD1cBaEBF2De08d9173bc095c", 18)
    )

    suspend fun scan(
        address: String,
        manualTokens: List<TokenConfig> = emptyList(),
        blockRange: Long = 50_000L,
        onProgress: (String) -> Unit
    ): List<ScanItem> = withContext(Dispatchers.IO) {
        require(blockRange in 1_000L..2_000_000L) { "Rentang blok harus antara 1.000 dan 2.000.000." }
        require(address.matches(Regex("^0x[a-fA-F0-9]{40}$"))) { "Alamat wallet tidak valid." }
        val found = mutableListOf<ScanItem>()
        val timestamp = System.currentTimeMillis()
        var successfulChains = 0
        chains.forEach { chain ->
            try {
                withContext(Dispatchers.Main) { onProgress("Menghubungi ${chain.name} (fallback RPC otomatis)…") }
                val nativeHex = rpc(chain, "eth_getBalance", org.json.JSONArray().put(address).put("latest"))
                val nativeRaw = BigInteger(nativeHex.removePrefix("0x").ifBlank { "0" }, 16)
                found += ScanItem(chain.name, chain.nativeSymbol, chain.nativeSymbol, "Native asset",
                    format(nativeRaw, 18), nativeRaw.toString(), 18, true, timestamp)
                successfulChains++

                val discovered = try {
                    discoverTokens(chain, address, blockRange) { message -> withContext(Dispatchers.Main) { onProgress(message) } }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { onProgress("Discovery log ${chain.name} gagal: ${e.message ?: "RPC error"}") }
                    emptyList()
                }
                val chainTokens = (tokens.filter { it.chain == chain.name } +
                    discovered + manualTokens.filter { it.chain == chain.name })
                    .distinctBy { it.address.lowercase() }
                chainTokens.forEach { token ->
                    try {
                        withContext(Dispatchers.Main) { onProgress("Membaca ${token.symbol} di ${chain.name}…") }
                        val data = "0x70a08231" + address.removePrefix("0x").lowercase().padStart(64, '0')
                        val result = rpc(chain, "eth_call", org.json.JSONArray()
                            .put(JSONObject().put("to", token.address).put("data", data)).put("latest"))
                        val raw = BigInteger(result.removePrefix("0x").ifBlank { "0" }, 16)
                        found += ScanItem(chain.name, token.name, token.symbol, token.address,
                            format(raw, token.decimals), raw.toString(), token.decimals, false, timestamp)
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { onProgress("Gagal membaca ${token.symbol}: ${e.message ?: "RPC error"}") }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onProgress("JARINGAN ${chain.name} GAGAL: ${e.message ?: "RPC tidak tersedia"}") }
            }
        }
        if (successfulChains == 0) throw IllegalStateException("Semua RPC gagal. Periksa koneksi internet atau coba lagi.")
        found
    }

    suspend fun inspectToken(chain: ChainConfig, contract: String): TokenConfig = withContext(Dispatchers.IO) {
        require(contract.matches(Regex("^0x[a-fA-F0-9]{40}$"))) { "Alamat kontrak token tidak valid." }
        val symbol = readText(chain, contract, "0x95d89b41").ifBlank { "TOKEN" }
        val name = readText(chain, contract, "0x06fdde03").ifBlank { symbol }
        val decimalsHex = rpc(chain, "eth_call", org.json.JSONArray()
            .put(JSONObject().put("to", contract).put("data", "0x313ce567")).put("latest"))
        val decimals = BigInteger(decimalsHex.removePrefix("0x").ifBlank { "0" }, 16).toInt().coerceIn(0, 36)
        TokenConfig(chain.name, name.take(48), symbol.take(16), contract, decimals)
    }

    private fun format(value: BigInteger, decimals: Int): String =
        BigDecimal(value).divide(BigDecimal.TEN.pow(decimals), decimals.coerceAtMost(8), RoundingMode.DOWN)
            .stripTrailingZeros().toPlainString()

    suspend fun rpcCall(chain: ChainConfig, method: String, params: org.json.JSONArray): String =
        withContext(Dispatchers.IO) { rpc(chain, method, params) }

    suspend fun rpcCall(url: String, method: String, params: org.json.JSONArray): String =
        withContext(Dispatchers.IO) { rpc(url, method, params) }

    private suspend fun discoverTokens(
        chain: ChainConfig,
        wallet: String,
        blockRange: Long,
        onProgress: suspend (String) -> Unit
    ): List<TokenConfig> = withContext(Dispatchers.IO) {
        val latest = BigInteger(rpc(chain, "eth_blockNumber", org.json.JSONArray()).removePrefix("0x"), 16)
        val from = (latest - BigInteger.valueOf(blockRange)).max(BigInteger.ZERO)
        var chunkSize = 2_000L
        val topicTransfer = "0xddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef"
        val walletTopic = "0x" + wallet.removePrefix("0x").lowercase().padStart(64, '0')
        val contracts = linkedSetOf<String>()
        var cursor = from
        while (cursor <= latest && contracts.size < 300) {
            val end = (cursor + BigInteger.valueOf(chunkSize) - BigInteger.ONE).min(latest)
            val filters = listOf(
                org.json.JSONArray().put(topicTransfer).put(JSONObject.NULL).put(walletTopic),
                org.json.JSONArray().put(topicTransfer).put(walletTopic)
            )
            try {
                for (topics in filters) {
                    val filter = JSONObject().put("fromBlock", "0x" + cursor.toString(16))
                        .put("toBlock", "0x" + end.toString(16)).put("topics", topics)
                    val logs = org.json.JSONArray(rpc(chain, "eth_getLogs", org.json.JSONArray().put(filter)))
                    for (i in 0 until logs.length()) {
                        val contract = logs.getJSONObject(i).optString("address")
                        if (contract.matches(Regex("^0x[a-fA-F0-9]{40}$"))) contracts.add(contract)
                        if (contracts.size >= 300) break
                    }
                }
            } catch (e: Exception) {
                if (chunkSize <= 100L) throw e
                chunkSize = (chunkSize / 2L).coerceAtLeast(100L)
                onProgress("RPC ${chain.name} membatasi log; rentang otomatis diperkecil menjadi $chunkSize blok.")
                continue
            }
            cursor = end + BigInteger.ONE
            if (chunkSize < 2_000L) chunkSize = (chunkSize * 2L).coerceAtMost(2_000L)
            onProgress("Discovery ${chain.name}: blok ${cursor.toString()} / ${latest.toString()}, ${contracts.size} kontrak")
        }
        contracts.mapNotNull { contract -> runCatching { inspectToken(chain, contract) }.getOrNull() }
    }

    private fun decodeHex(hex: String): ByteArray {
        val value = hex.removePrefix("0x")
        require(value.length % 2 == 0 && value.matches(Regex("[0-9a-fA-F]*")))
        return ByteArray(value.length / 2) { index ->
            value.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private suspend fun readText(chain: ChainConfig, contract: String, data: String): String {
        val raw = rpc(chain, "eth_call", org.json.JSONArray()
            .put(JSONObject().put("to", contract).put("data", data)).put("latest")).removePrefix("0x")
        if (raw.length < 64) return ""
        val offset = runCatching { BigInteger(raw.substring(0, 64), 16).toInt() * 2 }.getOrDefault(0)
        if (offset >= 0 && offset + 64 <= raw.length) {
            val length = runCatching { BigInteger(raw.substring(offset, offset + 64), 16).toInt() }.getOrDefault(0)
            if (length in 1..128 && offset + 64 + length * 2 <= raw.length) {
                return String(decodeHex(raw.substring(offset + 64, offset + 64 + length * 2)), Charsets.UTF_8).trim(0.toChar())
            }
        }
        return runCatching {
            String(decodeHex(raw.take(64)), Charsets.UTF_8).trim(0.toChar())
        }.getOrDefault("")
    }

    private fun rpc(chain: ChainConfig, method: String, params: org.json.JSONArray): String {
        var last: Exception? = null
        chain.rpcEndpoints.forEach { endpoint ->
            try {
                val knownChain = validatedChainIds[endpoint]
                if (knownChain != chain.chainId) {
                    val actualHex = rpc(endpoint, "eth_chainId", org.json.JSONArray())
                    val actual = BigInteger(actualHex.removePrefix("0x"), 16).longValueExact()
                    if (actual != chain.chainId) {
                        throw IllegalStateException("Endpoint $endpoint berada di chain ID $actual, seharusnya ${chain.chainId}.")
                    }
                    validatedChainIds[endpoint] = actual
                }
                return rpc(endpoint, method, params)
            } catch (e: Exception) { last = e }
        }
        throw IllegalStateException("Semua endpoint RPC ${chain.name} gagal atau salah jaringan: ${last?.message ?: "unknown error"}")
    }

    suspend fun checkRpc(chain: ChainConfig): List<String> = withContext(Dispatchers.IO) {
        chain.rpcEndpoints.map { endpoint ->
            val started = System.currentTimeMillis()
            try {
                val actual = BigInteger(rpc(endpoint, "eth_chainId", org.json.JSONArray()).removePrefix("0x"), 16).longValueExact()
                if (actual != chain.chainId) throw IllegalStateException("Chain ID $actual, seharusnya ${chain.chainId}")
                validatedChainIds[endpoint] = actual
                "${endpoint}:OK:${System.currentTimeMillis() - started}ms"
            } catch (e: Exception) {
                "${endpoint}:ERROR:${e.message ?: "RPC error"}"
            }
        }
    }

    private fun rpc(url: String, method: String, params: org.json.JSONArray): String {
        var last: Exception? = null
        repeat(2) { attempt ->
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 18_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                val payload = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params)
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
                val json = JSONObject(body)
                if (json.has("error")) throw IllegalStateException(json.getJSONObject("error").optString("message", "RPC error"))
                return json.getString("result")
            } catch (e: Exception) {
                last = e
                if (attempt == 0) Thread.sleep(250)
            } finally { connection.disconnect() }
        }
        throw IllegalStateException("RPC gagal setelah retry: ${last?.message ?: "unknown error"}")
    }
}
