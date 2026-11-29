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
            tokens.filter { it.chain == chain.name }.forEach { token ->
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
