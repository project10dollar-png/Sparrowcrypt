package com.sparrowcrypt.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

data class ChainConfig(val name: String, val chainId: Long, val rpc: String, val nativeSymbol: String)
data class TokenConfig(val chain: String, val name: String, val symbol: String, val address: String, val decimals: Int)
data class ScanItem(
    val chain: String, val name: String, val symbol: String, val contract: String,
    val balance: String, val rawBalance: String, val decimals: Int,
    val isNative: Boolean, val scannedAt: Long
)

object EvmScanner {
    val chains = listOf(
        ChainConfig("Ethereum", 1, "https://ethereum-rpc.publicnode.com", "ETH"),
        ChainConfig("Base", 8453, "https://base-rpc.publicnode.com", "ETH"),
        ChainConfig("Polygon", 137, "https://polygon-bor-rpc.publicnode.com", "POL"),
        ChainConfig("BNB Chain", 56, "https://bsc-rpc.publicnode.com", "BNB")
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

    suspend fun scan(address: String, onProgress: (String) -> Unit): List<ScanItem> = withContext(Dispatchers.IO) {
        require(address.matches(Regex("^0x[a-fA-F0-9]{40}$"))) { "Alamat wallet tidak valid." }
        val found = mutableListOf<ScanItem>()
        val timestamp = System.currentTimeMillis()
        chains.forEach { chain ->
            onProgress("Menghubungi ${chain.name}…")
            val nativeHex = rpc(chain.rpc, "eth_getBalance", org.json.JSONArray().put(address).put("latest"))
            val nativeRaw = BigInteger(nativeHex.removePrefix("0x").ifBlank { "0" }, 16)
            found += ScanItem(chain.name, chain.nativeSymbol, chain.nativeSymbol, "Native asset", format(nativeRaw, 18), nativeRaw.toString(), 18, true, timestamp)
            val discovered = runCatching { discoverTokens(chain, address) }.getOrElse {
                onProgress("Discovery token di chain gagal: " + (it.message ?: "RPC error"))
                emptyList()
            }
            val chainTokens = (tokens.filter { it.chain == chain.name } + discovered).distinctBy { it.address.lowercase() }
            chainTokens.forEach { token ->
                onProgress("Membaca ${token.symbol} di ${chain.name}…")
                val data = "0x70a08231" + address.removePrefix("0x").lowercase().padStart(64, '0')
                val result = rpc(chain.rpc, "eth_call", org.json.JSONArray().put(JSONObject().put("to", token.address).put("data", data)).put("latest"))
                val raw = BigInteger(result.removePrefix("0x").ifBlank { "0" }, 16)
                found += ScanItem(chain.name, token.name, token.symbol, token.address, format(raw, token.decimals), raw.toString(), token.decimals, false, timestamp)
            }
        }
        found
    }

    private fun format(value: BigInteger, decimals: Int): String =
        BigDecimal(value).divide(BigDecimal.TEN.pow(decimals), decimals.coerceAtMost(8), RoundingMode.DOWN).stripTrailingZeros().toPlainString()


    suspend fun rpcCall(url: String, method: String, params: org.json.JSONArray): String = withContext(Dispatchers.IO) {
        rpc(url, method, params)
    }

    private suspend fun discoverTokens(chain: ChainConfig, wallet: String): List<TokenConfig> = withContext(Dispatchers.IO) {
        val latest = BigInteger(rpc(chain.rpc, "eth_blockNumber", org.json.JSONArray()).removePrefix("0x"), 16)
        val from = (latest - BigInteger.valueOf(5000)).max(BigInteger.ZERO)
        val topicTransfer = "0xddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef"
        val walletTopic = "0x" + wallet.removePrefix("0x").lowercase().padStart(64, '0')
        val contracts = linkedSetOf<String>()
        listOf(
            org.json.JSONArray().put(topicTransfer).put(JSONObject.NULL).put(walletTopic),
            org.json.JSONArray().put(topicTransfer).put(walletTopic)
        ).forEach { topics ->
            val filter = JSONObject().put("fromBlock", "0x" + from.toString(16))
                .put("toBlock", "0x" + latest.toString(16)).put("topics", topics)
            val logs = org.json.JSONArray(rpc(chain.rpc, "eth_getLogs", org.json.JSONArray().put(filter)))
            for (i in 0 until logs.length()) {
                val address = logs.getJSONObject(i).optString("address")
                if (address.matches(Regex("^0x[a-fA-F0-9]{40}$"))) contracts.add(address)
            }
        }
        contracts.take(150).mapNotNull { contract ->
            runCatching {
                val symbol = readText(chain.rpc, contract, "0x95d89b41").ifBlank { "TOKEN" }
                val name = readText(chain.rpc, contract, "0x06fdde03").ifBlank { symbol }
                val decimalsHex = rpc(chain.rpc, "eth_call", org.json.JSONArray()
                    .put(JSONObject().put("to", contract).put("data", "0x313ce567")).put("latest"))
                val decimals = BigInteger(decimalsHex.removePrefix("0x").ifBlank { "0" }, 16).toInt().coerceIn(0, 36)
                TokenConfig(chain.name, name.take(48), symbol.take(16), contract, decimals)
            }.getOrNull()
        }
    }

    private fun readText(rpcUrl: String, contract: String, data: String): String {
        val raw = rpc(rpcUrl, "eth_call", org.json.JSONArray().put(JSONObject().put("to", contract).put("data", data)).put("latest")).removePrefix("0x")
        if (raw.length < 64) return ""
        val offset = runCatching { BigInteger(raw.substring(0, 64), 16).toInt() * 2 }.getOrDefault(0)
        if (offset >= 0 && offset + 64 <= raw.length) {
            val length = runCatching { BigInteger(raw.substring(offset, offset + 64), 16).toInt() }.getOrDefault(0)
            if (length in 1..128 && offset + 64 + length * 2 <= raw.length) {
                return String(org.web3j.utils.Numeric.hexStringToByteArray("0x" + raw.substring(offset + 64, offset + 64 + length * 2)), Charsets.UTF_8).trim(0.toChar())
            }
        }
        return runCatching { String(org.web3j.utils.Numeric.hexStringToByteArray("0x" + raw.take(64)), Charsets.UTF_8).trim(0.toChar()) }.getOrDefault("")
    }

    private fun rpc(url: String, method: String, params: org.json.JSONArray): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            val payload = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (json.has("error")) throw IllegalStateException(json.getJSONObject("error").optString("message", "RPC error"))
            return json.getString("result")
        } finally {
            connection.disconnect()
        }
    }
}
