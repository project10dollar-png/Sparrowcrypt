package com.sparrowcrypt.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.web3j.crypto.Credentials
import org.web3j.crypto.RawTransaction
import org.web3j.crypto.TransactionEncoder
import org.web3j.utils.Numeric
import java.math.BigInteger
import java.io.OutputStream

data class EligibilityResult(val success:Boolean,val returnData:String,val explanation:String)
data class TxSimulation(val gasLimit:BigInteger,val gasPrice:BigInteger,val estimatedFeeWei:BigInteger,val callResult:String)
data class TxReceipt(val transactionHash:String)

object EvmRecoveryEngine {
    private fun hex(value:BigInteger)= "0x"+value.toString(16)
    private fun cleanHex(value:String):String {
        val v=value.trim().removePrefix("0x")
        require(v.matches(Regex("([0-9a-fA-F]{2})*")) && v.isNotEmpty()) { "Calldata harus berupa byte hex (0x...)." }
        return "0x"+v
    }
    private fun address(value:String)=value.matches(Regex("^0x[a-fA-F0-9]{40}$"))

    suspend fun checkEligibility(chain:ChainConfig, contract:String, from:String, calldata:String):EligibilityResult {
        require(address(contract) && address(from)) { "Alamat kontrak atau wallet tidak valid." }
        val data=cleanHex(calldata)
        return try {
            val result=EvmScanner.rpcCall(chain.rpc,"eth_call",JSONArray().put(JSONObject().put("to",contract).put("from",from).put("data",data)).put("latest"))
            EligibilityResult(true,result,"eth_call berhasil. Ini hanya membuktikan pemanggilan baca berhasil; bukan bukti hak klaim atau kepemilikan.")
        } catch(e:Exception) {
            EligibilityResult(false,"",e.message ?: "Kontrak menolak panggilan.")
        }
    }

    suspend fun simulate(chain:ChainConfig, from:String, to:String, valueWei:String, calldata:String):TxSimulation {
        require(address(from) && address(to)) { "Alamat wallet atau tujuan tidak valid." }
        val value=valueWei.toBigIntegerOrNull() ?: throw IllegalArgumentException("Nilai harus berupa angka wei.")
        require(value.signum()>=0) { "Nilai transaksi tidak boleh negatif." }
        val data=cleanHex(calldata)
        val tx=JSONObject().put("from",from).put("to",to).put("value",hex(value)).put("data",data)
        val call=EvmScanner.rpcCall(chain.rpc,"eth_call",JSONArray().put(tx).put("latest"))
        val gas=BigInteger(EvmScanner.rpcCall(chain.rpc,"eth_estimateGas",JSONArray().put(tx)).removePrefix("0x"),16)
        val price=BigInteger(EvmScanner.rpcCall(chain.rpc,"eth_gasPrice",JSONArray()).removePrefix("0x"),16)
        val safeGas=gas.multiply(BigInteger.valueOf(120)).divide(BigInteger.valueOf(100))
        return TxSimulation(safeGas,price,safeGas.multiply(price),call)
    }

    suspend fun signAndBroadcast(chain:ChainConfig, context:Context, password:String, to:String, valueWei:String, calldata:String, simulation:TxSimulation):TxReceipt {
        require(address(to)) { "Alamat tujuan tidak valid." }
        val value=valueWei.toBigIntegerOrNull() ?: throw IllegalArgumentException("Nilai wei tidak valid.")
        require(value.signum()>=0)
        val credentials=LocalWallet.unlock(context,password)
        val nonce=BigInteger(EvmScanner.rpcCall(chain.rpc,"eth_getTransactionCount",JSONArray().put(credentials.address).put("pending")).removePrefix("0x"),16)
        val latestPrice=BigInteger(EvmScanner.rpcCall(chain.rpc,"eth_gasPrice",JSONArray()).removePrefix("0x"),16)
        val tx=RawTransaction.createTransaction(nonce,latestPrice,simulation.gasLimit,to,value,cleanHex(calldata))
        val signed=TransactionEncoder.signMessage(tx,chain.chainId,credentials)
        val raw=Numeric.toHexString(signed)
        val hash=EvmScanner.rpcCall(chain.rpc,"eth_sendRawTransaction",JSONArray().put(raw))
        return TxReceipt(hash)
    }
}
