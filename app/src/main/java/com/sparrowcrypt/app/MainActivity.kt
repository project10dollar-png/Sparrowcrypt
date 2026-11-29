package com.sparrowcrypt.app

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Black = Color(0xFF08080A)
private val PurpleBg = Color(0xFF10091C)
private val PanelBlack = Color(0xFF242426)
private val PanelPurple = Color(0xFF291D3B)
private val Green = Color(0xFF00C853)
private val Lavender = Color(0xFFB58AFF)
private val Muted = Color(0xFFAAAAAE)
private val White = Color(0xFFF7F7F7)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(applicationContext)
        val diagnostics = getSharedPreferences(CrashReporter.PREFS, MODE_PRIVATE)
        val previousCrash = diagnostics.getString(CrashReporter.KEY_LAST_CRASH, null)
        diagnostics.edit().remove(CrashReporter.KEY_LAST_CRASH).apply()
        try {
            setContent { SparrowcryptApp(previousCrash) }
        } catch (error: Throwable) {
            val detail = CrashReporter.describe(error)
            diagnostics.edit().putString(CrashReporter.KEY_LAST_CRASH, detail).commit()
            setContent {
                MaterialTheme {
                    AlertDialog(onDismissRequest = {}, title = { Text("Sparrowcrypt gagal dimuat") },
                        text = { Text(detail) },
                        confirmButton = { TextButton(onClick = { finish() }) { Text("TUTUP") } })
                }
            }
        }
    }
}

private object CrashReporter {
    const val PREFS = "sparrowcrypt_diagnostics"
    const val KEY_LAST_CRASH = "last_crash"
    @Volatile private var installed = false

    @Synchronized
    fun install(context: android.content.Context) {
        if (installed) return
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val report = describe(error, thread.name)
            runCatching {
                appContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                    .edit().putString(KEY_LAST_CRASH, report).commit()
            }
            if (previous != null) previous.uncaughtException(thread, error)
            else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
        installed = true
    }

    fun describe(error: Throwable, threadName: String = Thread.currentThread().name): String {
        val stack = Log.getStackTraceString(error)
        return "Thread: " + threadName + "\nJenis: " + error.javaClass.name +
            "\nPesan: " + (error.message ?: "(tidak ada pesan)") + "\n\nStack trace:\n" + stack
    }
}

private enum class Page { SCAN, RESULTS, WALLET, APPROVALS, SETTINGS }

@Composable
private fun SparrowcryptApp(previousCrash: String? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(Page.SCAN) }
    var purpleTheme by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var startupErrorDialog by remember { mutableStateOf(previousCrash) }
    var sort by remember { mutableStateOf("Terbaru") }
    var sortMenu by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var blockRangeText by remember { mutableStateOf("50000") }
    var showZeroBalances by remember { mutableStateOf(true) }
    val rpcHealth = remember { mutableStateListOf<String>() }
    var rpcChecking by remember { mutableStateOf(false) }
    var detectedClaimFunctions by remember { mutableStateOf<List<String>>(emptyList()) }
    val txHistory = remember { mutableStateListOf<String>().apply {
        addAll(context.getSharedPreferences("sparrowcrypt_history", android.content.Context.MODE_PRIVATE)
            .getString("entries", "").orEmpty().lineSequence().filter { it.isNotBlank() }.take(30))
    } }
    var scanStatus by remember { mutableStateOf("Belum ada pemindaian") }
    var scanError by remember { mutableStateOf<String?>(null) }
    val scanWarnings = remember { mutableStateListOf<String>() }
    val results = remember { mutableStateListOf<ScanItem>() }
    val manualTokens = remember {
        mutableStateListOf<TokenConfig>().apply {
            val saved = context.getSharedPreferences("sparrowcrypt_manual_tokens", android.content.Context.MODE_PRIVATE)
                .getString("tokens", "[]").orEmpty()
            runCatching {
                val array = org.json.JSONArray(saved)
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(TokenConfig(
                        item.getString("chain"), item.getString("name"), item.getString("symbol"),
                        item.getString("address"), item.getInt("decimals")
                    ))
                }
            }
        }
    }
    var manualTokenAddress by remember { mutableStateOf("") }
    var seedPhrase by remember { mutableStateOf("") }
    var importPassword by remember { mutableStateOf("") }
    var importBusy by remember { mutableStateOf(false) }
    var importMode by remember { mutableStateOf("seed") }
    var pendingKeystoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var claimTemplate by remember { mutableStateOf(EvmRecoveryEngine.claimTemplates.first()) }
    var claimArgs by remember { mutableStateOf("") }
    var claimMenu by remember { mutableStateOf(false) }
    var walletAddress by remember { mutableStateOf(runCatching { LocalWallet.address(context) }.getOrElse { error ->
        startupErrorDialog = CrashReporter.describe(error, "startup")
        null
    }) }
    var scanAddress by remember(walletAddress) { mutableStateOf(walletAddress.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var creatingWallet by remember { mutableStateOf(false) }
    var mnemonicToShow by remember { mutableStateOf<String?>(null) }
    var mnemonicConfirmation by remember { mutableStateOf("") }
    var walletAddressToShow by remember { mutableStateOf<String?>(null) }
    var inspectContract by remember { mutableStateOf("") }
    var inspectCalldata by remember { mutableStateOf("0x") }
    var inspectStatus by remember { mutableStateOf("Masukkan kontrak dan calldata.") }
    var allowanceOwner by remember(walletAddress) { mutableStateOf(walletAddress.orEmpty()) }
    var allowanceToken by remember { mutableStateOf("") }
    var allowanceSpender by remember { mutableStateOf("") }
    var allowanceStatus by remember { mutableStateOf("Masukkan alamat token dan spender untuk membaca allowance.") }
    var allowanceRaw by remember { mutableStateOf<String?>(null) }
    var allowanceBusy by remember { mutableStateOf(false) }
    var txTo by remember { mutableStateOf("") }
    var txValue by remember { mutableStateOf("0") }
    var txData by remember { mutableStateOf("0x") }
    var txPassword by remember { mutableStateOf("") }
    var txStatus by remember { mutableStateOf("Belum disimulasikan.") }
    var txHash by remember { mutableStateOf<String?>(null) }
    var txSimulation by remember { mutableStateOf<TxSimulation?>(null) }
    var txBusy by remember { mutableStateOf(false) }
    var selectedChain by remember { mutableStateOf(EvmScanner.chains.first()) }
    var chainMenu by remember { mutableStateOf(false) }
    val keystoreImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingKeystoreUri = uri
            importMode = "keystore"
            confirmImport = true
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { LocalWallet.exportEncryptedKeystore(context, uri) }
                notice = "Backup keystore terenkripsi berhasil diekspor."
            } catch (e: Exception) { notice = e.message ?: "Ekspor backup gagal." }
        }
    }

    val bg = if (purpleTheme) PurpleBg else Black
    val panel = if (purpleTheme) PanelPurple else PanelBlack
    val accent = if (purpleTheme) Lavender else Green
    val nonZero = results.filter { runCatching { BigDecimal(it.rawBalance).signum() > 0 }.getOrDefault(false) }
    val visibleResults = if (showZeroBalances) results.toList() else nonZero
    val sorted = when (sort) {
        "Saldo terbesar" -> visibleResults.sortedByDescending { BigDecimal(it.balance) }
        "Saldo terkecil" -> visibleResults.sortedBy { BigDecimal(it.balance) }
        "Terlama" -> visibleResults.sortedBy { it.scannedAt }
        else -> visibleResults.sortedByDescending { it.scannedAt }
    }

    MaterialTheme(colorScheme = darkColorScheme(background = bg, surface = panel, primary = accent, onBackground = White, onSurface = White, secondary = Lavender)) {
        Scaffold(
            containerColor = bg,
            bottomBar = {
                NavigationBar(containerColor = panel, contentColor = White) {
                    NavigationBarItem(page == Page.SCAN, { page = Page.SCAN }, icon = { Icon(Icons.Default.Radar, null) }, label = { Text("Scan") })
                    NavigationBarItem(page == Page.RESULTS, { page = Page.RESULTS }, icon = { Icon(Icons.Default.FactCheck, null) }, label = { Text("Results") })
                    NavigationBarItem(page == Page.WALLET, { page = Page.WALLET }, icon = { Icon(Icons.Default.AccountBalanceWallet, null) }, label = { Text("Wallet") })
                    NavigationBarItem(page == Page.APPROVALS, { page = Page.APPROVALS }, icon = { Icon(Icons.Default.Security, null) }, label = { Text("Allowance") })
                    NavigationBarItem(page == Page.SETTINGS, { page = Page.SETTINGS }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().background(bg).padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("SPARROWCRYPT", color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("TOKEN RECOVERY & BALANCE SCANNER", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                    }
                }
                when (page) {
                    Page.SCAN -> {
                        item {
                            FlowCard("Global Blockchain Scanner", "RPC langsung ke jaringan EVM yang didukung", panel) {
                                Text(if (walletAddress == null) "Mode publik: masukkan alamat wallet untuk memindai tanpa membuat wallet." else "Wallet aktif tersedia; Anda juga dapat memindai alamat publik lain.", color = Muted, fontSize = 12.sp)
                                OutlinedTextField(
                                    value = scanAddress,
                                    onValueChange = { scanAddress = it.trim() },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Alamat wallet publik (0x...)") },
                                    placeholder = { Text("Tempel alamat EVM yang ingin dipindai") },
                                    singleLine = true,
                                    supportingText = { Text("Hanya membaca blockchain. Tidak memerlukan seed phrase atau private key.") }
                                )
                                Text(scanStatus, color = if (scanError == null) accent else Color(0xFFFF7777), fontSize = 12.sp)
                                OutlinedTextField(
                                    value = blockRangeText,
                                    onValueChange = { blockRangeText = it.filter(Char::isDigit) },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Rentang discovery (blok, 1.000–2.000.000)") },
                                    singleLine = true
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tampilkan token saldo 0", color = Muted, modifier = Modifier.weight(1f))
                                    Switch(checked = showZeroBalances, onCheckedChange = { showZeroBalances = it })
                                }
                                Button(
                                    enabled = !scanning && scanAddress.matches(Regex("^0x[a-fA-F0-9]{40}$")),
                                    onClick = {
                                        val address = scanAddress.trim()
                                        scanning = true
                                        scanError = null
                                        scanWarnings.clear()
                                        val selectedRange = blockRangeText.toLongOrNull()?.coerceIn(1_000L, 2_000_000L) ?: 50_000L
                                        blockRangeText = selectedRange.toString()
                                        scanStatus = "Memulai koneksi RPC…"
                                        scope.launch {
                                            try {
                                                val found = EvmScanner.scan(address, manualTokens.toList(), selectedRange) { status ->
                                                    scanStatus = status
                                                    if (status.startsWith("JARINGAN") || status.startsWith("Discovery log") || status.startsWith("Gagal membaca")) {
                                                        if (scanWarnings.size < 30) scanWarnings.add(status)
                                                    }
                                                }
                                                results.clear()
                                                results.addAll(found)
                                                scanStatus = "Selesai: ${found.size} aset diperiksa; ${scanWarnings.size} peringatan RPC/discovery."
                                                page = Page.RESULTS
                                            } catch (e: Exception) {
                                                scanError = e.message ?: "Pemindaian gagal."
                                                scanStatus = "Pemindaian gagal: ${scanError}"
                                            } finally { scanning = false }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    if (scanning) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Black)
                                    else Text("MULAI PEMINDAIAN", color = Black, fontWeight = FontWeight.Bold)
                                }
                                if (walletAddress == null) {
                                    OutlinedButton(onClick = { page = Page.WALLET }, modifier = Modifier.fillMaxWidth()) { Text("BUAT / IMPORT WALLET (OPSIONAL)") }
                                }
                                scanError?.let { Text(it, color = Color(0xFFFF7777), fontSize = 12.sp) }
                            }
                        }
                        item { FlowArrow() }
                        item {
                            FlowCard("Eligibility & Recovery Checker", "Pemeriksaan saldo dan kandidat token", panel) {
                                Text("Pemeriksaan kontrak sembarang (eth_call):", color = White, fontWeight = FontWeight.Bold)
                                Box {
                                    OutlinedButton(onClick = { chainMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(selectedChain.name); Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null) }
                                    DropdownMenu(expanded = chainMenu, onDismissRequest = { chainMenu = false }) {
                                        EvmScanner.chains.forEach { chain -> DropdownMenuItem(text = { Text(chain.name) }, onClick = { selectedChain = chain; chainMenu = false; txSimulation = null }) }
                                    }
                                }
                                OutlinedTextField(value = inspectContract, onValueChange = { inspectContract = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Alamat kontrak") }, singleLine = true)
                                OutlinedTextField(value = inspectCalldata, onValueChange = { inspectCalldata = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Calldata hex") })
                                Button(enabled = !txBusy && scanAddress.matches(Regex("^0x[a-fA-F0-9]{40}$")), onClick = {
                                    val owner = scanAddress.trim()
                                    txBusy = true
                                    scope.launch {
                                        try {
                                            val checked = EvmRecoveryEngine.checkEligibility(selectedChain, inspectContract, owner, inspectCalldata)
                                            inspectStatus = if (checked.success) "Call berhasil: ${checked.returnData.take(120)}. ${checked.explanation}" else "Call gagal: ${checked.explanation}"
                                        } catch (e: Exception) { inspectStatus = e.message ?: "Pemeriksaan gagal." }
                                        finally { txBusy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("PERIKSA ELIGIBILITY") }
                                Text(inspectStatus, color = Muted, fontSize = 11.sp)
                                OutlinedButton(
                                    enabled = !txBusy && inspectContract.matches(Regex("^0x[a-fA-F0-9]{40}$")),
                                    onClick = {
                                        txBusy = true
                                        scope.launch {
                                            try {
                                                detectedClaimFunctions = EvmRecoveryEngine.detectCommonClaimFunctions(selectedChain, inspectContract.trim())
                                                inspectStatus = if (detectedClaimFunctions.isEmpty())
                                                    "Selector klaim umum tidak ditemukan pada bytecode. Ini bukan bukti kontrak tidak memiliki fungsi klaim."
                                                else "Kandidat selector pada bytecode: ${detectedClaimFunctions.joinToString()}. Wajib cocokkan ABI resmi."
                                            } catch (e: Exception) { inspectStatus = "Deteksi selector gagal: ${e.message}" }
                                            finally { txBusy = false }
                                        }
                                    }, modifier = Modifier.fillMaxWidth()
                                ) { Text("DETEKSI KANDIDAT FUNGSI CLAIM") }
                                Text("Deteksi bytecode hanya heuristik; selector bisa tidak terlihat atau muncul sebagai data. Bukan bukti eligibility.", color = Color(0xFFFFC857), fontSize = 10.sp)
                                Text("Tambah token manual (alamat kontrak ERC-20):", color = White, fontWeight = FontWeight.Bold)
                                OutlinedTextField(value = manualTokenAddress, onValueChange = { manualTokenAddress = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Alamat kontrak token") }, singleLine = true)
                                OutlinedButton(enabled = manualTokenAddress.isNotBlank() && !txBusy, onClick = {
                                    txBusy = true
                                    scope.launch {
                                        try {
                                            val token = EvmScanner.inspectToken(selectedChain, manualTokenAddress.trim())
                                            manualTokens.removeAll { it.chain == token.chain && it.address.equals(token.address, true) }
                                            manualTokens.add(token)
                                            val savedTokens = org.json.JSONArray()
                                            manualTokens.forEach { item ->
                                                savedTokens.put(org.json.JSONObject()
                                                    .put("chain", item.chain).put("name", item.name)
                                                    .put("symbol", item.symbol).put("address", item.address)
                                                    .put("decimals", item.decimals))
                                            }
                                            context.getSharedPreferences("sparrowcrypt_manual_tokens", android.content.Context.MODE_PRIVATE)
                                                .edit().putString("tokens", savedTokens.toString()).commit()
                                            manualTokenAddress = ""
                                            notice = "Token ${token.symbol} (${token.name}) ditambahkan. Jalankan scan untuk membaca saldo."
                                        } catch (e: Exception) { notice = "Token gagal ditambahkan: ${e.message}" }
                                        finally { txBusy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("VALIDASI & TAMBAH TOKEN") }
                                if (manualTokens.isNotEmpty()) Text("Token manual: ${manualTokens.joinToString { it.symbol + " (" + it.chain + ")" }}", color = accent, fontSize = 11.sp)
                                Divider(color = Muted.copy(alpha = 0.3f))
                                Text("Simulasi dan signing transaksi", color = White, fontWeight = FontWeight.Bold)
                                OutlinedTextField(value = txTo, onValueChange = { txTo = it; txSimulation = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Alamat tujuan / kontrak") }, singleLine = true)
                                OutlinedTextField(value = txValue, onValueChange = { txValue = it; txSimulation = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Nilai native coin (wei)") }, singleLine = true)
                                OutlinedTextField(value = txData, onValueChange = { txData = it; txSimulation = null }, modifier = Modifier.fillMaxWidth(), label = { Text("Calldata transaksi (hex)") })
                                Button(enabled = !txBusy && walletAddress != null, onClick = {
                                    val owner = walletAddress ?: return@Button
                                    txBusy = true
                                    scope.launch {
                                        try {
                                            val sim = EvmRecoveryEngine.simulate(selectedChain, owner, txTo, txValue, txData)
                                            txSimulation = sim
                                            val returnPreview = sim.callResult.take(130).ifBlank { "(kosong)" }
                                            txStatus = "Simulasi sukses. Gas limit ${sim.gasLimit}; gas price ${sim.gasPrice}; biaya ${sim.estimatedFeeWei} wei. Return data eth_call: $returnPreview. Dekode jumlah token memerlukan ABI fungsi yang benar."
                                        } catch (e: Exception) { txSimulation = null; txStatus = "Simulasi gagal: ${e.message}" }
                                        finally { txBusy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("SIMULASIKAN TRANSAKSI") }
                                Text(txStatus, color = Muted, fontSize = 11.sp)
                                OutlinedTextField(value = txPassword, onValueChange = { txPassword = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Kata sandi wallet") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                                Button(enabled = !txBusy && txSimulation != null && txPassword.isNotBlank(), onClick = {
                                    val sim = txSimulation ?: return@Button
                                    txBusy = true
                                    scope.launch {
                                        try {
                                            val sent = EvmRecoveryEngine.signAndBroadcast(selectedChain, context, txPassword, txTo, txValue, txData, sim)
                                            txHash = sent.transactionHash
                                            txStatus = "Transaksi sudah di-broadcast. Hash: ${sent.transactionHash}. Menunggu konfirmasi…"
                                            txPassword = ""
                                            txSimulation = null
                                            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                                            val pendingLine = "$timestamp | ${selectedChain.name} | PENDING | ${sent.transactionHash}"
                                            txHistory.add(0, pendingLine)
                                            while (txHistory.size > 30) txHistory.removeAt(txHistory.lastIndex)
                                            context.getSharedPreferences("sparrowcrypt_history", android.content.Context.MODE_PRIVATE)
                                                .edit().putString("entries", txHistory.joinToString("\n")).commit()
                                            val receipt = EvmRecoveryEngine.waitForReceipt(selectedChain, sent.transactionHash) { status -> txStatus = status }
                                            txStatus = when (receipt?.status) {
                                                "SUCCESS" -> "TRANSAKSI BERHASIL dikonfirmasi di blok ${receipt.blockNumber ?: "?"}. Hash: ${sent.transactionHash}"
                                                "REVERTED" -> "TRANSAKSI REVERTED di chain. Hash: ${sent.transactionHash}"
                                                else -> "Masih pending / belum ada receipt setelah 60 detik. Periksa explorer dengan hash: ${sent.transactionHash}"
                                            }
                                            val finalLine = "$timestamp | ${selectedChain.name} | ${receipt?.status ?: "PENDING"} | ${sent.transactionHash}"
                                            val oldIndex = txHistory.indexOfFirst { it.endsWith(sent.transactionHash) }
                                            if (oldIndex >= 0) txHistory[oldIndex] = finalLine else txHistory.add(0, finalLine)
                                            context.getSharedPreferences("sparrowcrypt_history", android.content.Context.MODE_PRIVATE)
                                                .edit().putString("entries", txHistory.joinToString("\n")).commit()
                                        } catch (e: Exception) {
                                            txStatus = "Signing/pengiriman gagal: ${e.message}"
                                            val failedLine = "${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())} | ${selectedChain.name} | FAILED | ${txHash ?: "belum ada hash"}"
                                            txHistory.add(0, failedLine)
                                            while (txHistory.size > 30) txHistory.removeAt(txHistory.lastIndex)
                                            context.getSharedPreferences("sparrowcrypt_history", android.content.Context.MODE_PRIVATE)
                                                .edit().putString("entries", txHistory.joinToString("\n")).apply()
                                        }
                                        finally { txBusy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB45309))) { Text("SAYA SETUJU — SIGN & KIRIM", color = White) }
                                Text("Signing lokal. Periksa jaringan, tujuan, calldata, nilai, dan biaya. eth_call sukses bukan bukti hak klaim.", color = Color(0xFFFFC857), fontSize = 11.sp)
                                Text("Hash transaksi: ${txHash ?: "belum ada"}", color = Muted, fontSize = 10.sp)
                            }
                        }
                        item { FlowArrow() }
                        item {
                            FlowCard("Claim / Recovery Engine", "Template calldata umum dengan pemeriksaan manual", panel) {
                                Text("Pilih pola fungsi yang sesuai ABI kontrak. Template hanya menyusun calldata; tidak menjamin eligibility.", color = Muted, fontSize = 12.sp)
                                Box {
                                    OutlinedButton(onClick = { claimMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(claimTemplate); Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null) }
                                    DropdownMenu(expanded = claimMenu, onDismissRequest = { claimMenu = false }) {
                                        EvmRecoveryEngine.claimTemplates.forEach { template ->
                                            DropdownMenuItem(text = { Text(template) }, onClick = { claimTemplate = template; claimMenu = false })
                                        }
                                    }
                                }
                                OutlinedTextField(value = claimArgs, onValueChange = { claimArgs = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Argumen template") })
                                Text(if (claimTemplate.startsWith("Merkle")) "Format: index,address,amount,proof1;proof2;... (proof 32-byte hex)" else "Argumen angka/alamat dipisahkan koma. claim() tidak membutuhkan argumen.", color = Muted, fontSize = 10.sp)
                                Button(enabled = walletAddress != null && inspectContract.matches(Regex("^0x[a-fA-F0-9]{40}$")), onClick = {
                                    try {
                                        val data = EvmRecoveryEngine.buildClaimCalldata(claimTemplate, claimArgs, walletAddress!!)
                                        inspectCalldata = data
                                        txData = data
                                        txTo = inspectContract
                                        txSimulation = null
                                        txStatus = "Calldata dibuat. Jalankan pemeriksaan dan simulasi sebelum signing."
                                        notice = "Calldata berhasil dibuat. Ini belum membuktikan eligibility."
                                    } catch (e: Exception) { notice = "Gagal membuat calldata: ${e.message}" }
                                }, modifier = Modifier.fillMaxWidth()) { Text("BUAT CALLDATA DARI TEMPLATE") }
                                Text("Merkle proof harus diperoleh dari sumber resmi proyek. Template tidak membuat atau menebak proof.", color = Color(0xFFFFC857), fontSize = 11.sp)
                            }
                        }
                        item { FlowArrow() }
                        item {
                            Card(modifier = Modifier.fillMaxWidth().clickable { page = Page.WALLET }, colors = CardDefaults.cardColors(containerColor = bg), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, accent)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Icon(Icons.Default.AccountBalanceWallet, null, tint = accent, modifier = Modifier.size(36.dp))
                                    Text("Recovery Wallet", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                    Text(walletAddress?.let { it.take(10) + "…" + it.takeLast(8) } ?: "Wallet belum dibuat", color = Muted, fontSize = 13.sp)
                                    Text("BUKA WALLET", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item { OutlinedButton(onClick = { page = Page.RESULTS }, modifier = Modifier.fillMaxWidth()) { Text("LIHAT HASIL PEMINDAIAN") } }
                    }
                    Page.RESULTS -> {
                        item {
                            Text("HASIL PEMINDAIAN", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Text(scanStatus, color = Muted, fontSize = 12.sp)
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                StatusTile("Aset dengan saldo", nonZero.size.toString(), Green, panel, Modifier.weight(1f))
                                StatusTile("Jaringan diperiksa", EvmScanner.chains.size.toString(), Lavender, panel, Modifier.weight(1f))
                            }
                        }
                        item {
                            Box {
                                OutlinedButton(onClick = { sortMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.Sort, null); Spacer(Modifier.width(8.dp)); Text("Urutan: $sort"); Spacer(Modifier.weight(1f)); Icon(Icons.Default.ArrowDropDown, null)
                                }
                                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                    listOf("Saldo terbesar", "Saldo terkecil", "Terbaru", "Terlama").forEach { option ->
                                        DropdownMenuItem(text = { Text(option) }, onClick = { sort = option; sortMenu = false })
                                    }
                                }
                            }
                        }
                        if (sorted.isEmpty()) {
                            item { EmptyResultsCard(panel, accent, "Belum ditemukan saldo positif pada token yang diperiksa.") }
                        } else {
                            items(sorted) { item -> ScanResultCard(item, panel, accent) }
                        }
                        item {
                            Text("Discovery mencari event ERC-20 Transfer dalam ${blockRangeText} blok terakhir per jaringan, per potongan 2.000 blok. Token bersaldo 0 tetap dapat ditampilkan sebagai riwayat kontrak yang pernah terdeteksi; ini bukan bukti token pernah diklaim atau masih dapat dipulihkan.", color = Muted, fontSize = 11.sp)
                            scanWarnings.forEach { warning -> Text("• $warning", color = Color(0xFFFFC857), fontSize = 10.sp) }
                        }
                        item { OutlinedButton(enabled = !scanning && walletAddress != null, onClick = { page = Page.SCAN }, modifier = Modifier.fillMaxWidth()) { Text("KEMBALI KE PEMINDAIAN") } }
                    }
                    Page.WALLET -> {
                        item { Text("RECOVERY WALLET", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Default.AccountBalanceWallet, null, tint = accent, modifier = Modifier.size(40.dp))
                                    if (walletAddress == null) {
                                        Text("Buat wallet baru", color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                        Text("Wallet dibuat di penyimpanan privat aplikasi sebagai Web3 keystore terenkripsi. Kata sandi tidak dikirim ke jaringan.", color = Muted, fontSize = 13.sp)
                                        OutlinedTextField(value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Kata sandi wallet") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                                        Button(enabled = !creatingWallet && password.length >= 10, onClick = {
                                            creatingWallet = true
                                            scope.launch {
                                                try {
                                                    val created = withContext(Dispatchers.IO) { LocalWallet.create(context, password) }
                                                    walletAddress = created.address
                                                    walletAddressToShow = created.address
                                                    mnemonicToShow = created.mnemonic
                                                    password = ""
                                                } catch (e: Exception) {
                                                    startupErrorDialog = CrashReporter.describe(e, "wallet-create")
                                                } catch (e: LinkageError) {
                                                    startupErrorDialog = CrashReporter.describe(e, "wallet-crypto-linkage")
                                                } finally {
                                                    creatingWallet = false
                                                }
                                            }
                                        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                                            if (creatingWallet) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Black) else Text("BUAT WALLET", color = Black, fontWeight = FontWeight.Bold)
                                        }
                                        Text("Simpan recovery phrase secara offline. Siapa pun yang memilikinya dapat menguasai wallet.", color = Color(0xFFFFC857), fontSize = 12.sp)
                                    } else {
                                        Text("Wallet aktif", color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                        Text(walletAddress!!, color = accent, fontSize = 12.sp)
                                        Text("Keystore terenkripsi disimpan di direktori privat aplikasi. Jangan hapus data aplikasi sebelum membuat backup aman.", color = Muted, fontSize = 12.sp)
                                        OutlinedButton(onClick = { backupLauncher.launch("sparrowcrypt-keystore.json") }, modifier = Modifier.fillMaxWidth()) { Text("EKSPOR BACKUP KEYSTORE TERENKRIPSI") }
                                        Text("Keystore tetap dienkripsi dengan kata sandi wallet. Simpan file dan kata sandi secara terpisah.", color = Color(0xFFFFC857), fontSize = 11.sp)
                                        Button(onClick = { page = Page.SCAN }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("PINDAI WALLET INI", color = Black) }
                                    }
                                    Divider(color = Muted.copy(alpha = 0.3f))
                                    Text("IMPORT / RESTORE WALLET", color = White, fontWeight = FontWeight.Bold)
                                    Text("Seed phrase diproses lokal dan tidak dikirim ke RPC. Import mengganti alamat wallet aktif pada aplikasi ini.", color = Muted, fontSize = 11.sp)
                                    OutlinedTextField(value = seedPhrase, onValueChange = { seedPhrase = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Recovery phrase BIP-39 (12/15/18/21/24 kata)") })
                                    OutlinedTextField(value = importPassword, onValueChange = { importPassword = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Kata sandi baru / kata sandi keystore") }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                                    Button(enabled = !importBusy && seedPhrase.isNotBlank() && importPassword.length >= 10, onClick = {
                                        importMode = "seed"
                                        confirmImport = true
                                    }, modifier = Modifier.fillMaxWidth()) { Text("VALIDASI & IMPORT SEED PHRASE") }
                                    OutlinedButton(enabled = !importBusy && importPassword.isNotBlank(), onClick = {
                                        keystoreImportLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                    }, modifier = Modifier.fillMaxWidth()) { Text("IMPORT FILE KEYSTORE JSON") }
                                    Text("File JSON harus merupakan Web3 keystore terenkripsi. Gunakan kata sandi yang benar. Jangan bagikan seed phrase atau file backup.", color = Color(0xFFFFC857), fontSize = 11.sp)
                                }
                            }
                        }
                        item { Text("Transaksi hanya dikirim setelah simulasi dan persetujuan eksplisit. Periksa hash dan receipt untuk status akhir.", color = Muted, fontSize = 13.sp) }
                    }
                    Page.APPROVALS -> {
                        item { Text("ALLOWANCE & APPROVAL CHECKER", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        item {
                            FlowCard("Periksa izin ERC-20", "Baca allowance alamat publik tanpa perlu membuat wallet", panel) {
                                Text("Allowance adalah batas token yang boleh dipindahkan oleh kontrak spender atas izin wallet. Pemeriksaan ini hanya membaca blockchain dan tidak memerlukan private key.", color = Muted, fontSize = 12.sp)
                                OutlinedTextField(value = allowanceOwner, onValueChange = { allowanceOwner = it.trim() }, modifier = Modifier.fillMaxWidth(), label = { Text("Alamat pemilik / owner (0x...)") }, singleLine = true)
                                OutlinedTextField(value = allowanceToken, onValueChange = { allowanceToken = it.trim() }, modifier = Modifier.fillMaxWidth(), label = { Text("Alamat kontrak token ERC-20") }, singleLine = true)
                                OutlinedTextField(value = allowanceSpender, onValueChange = { allowanceSpender = it.trim() }, modifier = Modifier.fillMaxWidth(), label = { Text("Alamat spender / dApp") }, singleLine = true)
                                Button(enabled = !allowanceBusy && allowanceOwner.matches(Regex("^0x[a-fA-F0-9]{40}$")) && allowanceToken.matches(Regex("^0x[a-fA-F0-9]{40}$")) && allowanceSpender.matches(Regex("^0x[a-fA-F0-9]{40}$")), onClick = {
                                    allowanceBusy = true
                                    allowanceRaw = null
                                    scope.launch {
                                        try {
                                            val owner = allowanceOwner.trim()
                                            val data = "0xdd62ed3e" + owner.removePrefix("0x").lowercase().padStart(64, '0') + allowanceSpender.removePrefix("0x").lowercase().padStart(64, '0')
                                            val result = EvmScanner.rpcCall(selectedChain, "eth_call", org.json.JSONArray().put(org.json.JSONObject().put("to", allowanceToken).put("data", data)).put("latest"))
                                            val raw = java.math.BigInteger(result.removePrefix("0x").ifBlank { "0" }, 16)
                                            allowanceRaw = raw.toString()
                                            allowanceStatus = if (raw.signum() == 0) "Allowance = 0. Tidak ada izin token aktif untuk pasangan alamat ini." else "Allowance aktif terdeteksi: $raw unit terkecil token. Periksa decimals token untuk konversi ke jumlah token."
                                        } catch (e: Exception) { allowanceStatus = "Gagal membaca allowance: " + (e.message ?: "RPC error") }
                                        finally { allowanceBusy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) {
                                    if (allowanceBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Text("BACA ALLOWANCE")
                                }
                                Text(allowanceStatus, color = if (allowanceRaw != null && allowanceRaw != "0") Color(0xFFFFC857) else Muted, fontSize = 12.sp)
                                if (allowanceRaw != null && allowanceRaw != "0") {
                                    Text("Owner: " + allowanceOwner, color = Muted, fontSize = 10.sp)
                                    Text("Chain: " + selectedChain.name, color = Muted, fontSize = 10.sp)
                                    Button(onClick = {
                                        txTo = allowanceToken
                                        txValue = "0"
                                        txData = "0x095ea7b3" + allowanceSpender.removePrefix("0x").lowercase().padStart(64, '0') + "0".repeat(64)
                                        txSimulation = null
                                        txStatus = "Data revoke disiapkan. Simulasikan dan periksa detail transaksi sebelum mengirim."
                                        page = Page.SCAN
                                    }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC857))) {
                                        Text("SIAPKAN REVOKE (SET ALLOWANCE = 0)", color = Black, fontWeight = FontWeight.Bold)
                                    }
                                    Text("Tombol hanya menyiapkan calldata approve(spender, 0). Transaksi tidak dikirim otomatis. Lanjutkan ke simulasi, masukkan kata sandi, dan setujui sendiri.", color = Color(0xFFFFC857), fontSize = 11.sp)
                                }
                            }
                        }
                        item {
                            Text("Batasan penting: blockchain tidak menyediakan daftar universal untuk menemukan semua spender yang pernah diberi izin. Masukkan alamat token dan spender dari riwayat dApp / halaman approvals explorer. Pemeriksaan dilakukan pada jaringan yang sedang dipilih. Nilai allowance dibaca dalam unit terkecil token karena decimals berbeda-beda.", color = Muted, fontSize = 11.sp)
                        }
                    }
                    Page.SETTINGS -> {
                        item { Text("PENGATURAN", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(16.dp)) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Tema ungu", color = White, fontWeight = FontWeight.SemiBold)
                                        Text("Nonaktifkan untuk tema hitam", color = Muted, fontSize = 12.sp)
                                    }
                                    Switch(checked = purpleTheme, onCheckedChange = { purpleTheme = it })
                                }
                            }
                        }
                        item {
                            var updateBusy by remember { mutableStateOf(false) }
                            var updateMessage by remember { mutableStateOf("Periksa GitHub Releases untuk mendapatkan APK debug terbaru.") }
                            FlowCard("PEMBARUAN APLIKASI", "Unduh dan pasang versi Sparrowcrypt terbaru", panel) {
                                Text(updateMessage, color = Muted, fontSize = 12.sp)
                                Button(enabled = !updateBusy, onClick = {
                                    updateBusy = true
                                    updateMessage = "Memeriksa rilis terbaru dan mengunduh APK…"
                                    scope.launch {
                                        try {
                                            updateMessage = withContext(Dispatchers.IO) {
                                                SparrowcryptUpdater.checkDownloadAndInstall(context)
                                            }
                                        } catch (e: Exception) {
                                            updateMessage = "Pembaruan gagal: " + (e.message ?: "kesalahan tidak diketahui")
                                        } finally { updateBusy = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) {
                                    if (updateBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Text("PERIKSA & PERBARUI APK")
                                }
                                Text("Pemasangan memerlukan persetujuan Android. Jika diminta, izinkan pemasangan aplikasi dari Sparrowcrypt.", color = Color(0xFFFFC857), fontSize = 11.sp)
                            }
                        }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text("JARINGAN AKTIF", color = White, fontWeight = FontWeight.Bold)
                                    EvmScanner.chains.forEach { chain ->
                                        Text("• ${chain.name} — ${chain.nativeSymbol} (Chain ID ${chain.chainId})", color = Muted, fontSize = 12.sp)
                                        Text("RPC utama + ${chain.rpcFallbacks.size} fallback endpoint", color = Muted, fontSize = 10.sp)
                                    }
                                    OutlinedButton(enabled = !rpcChecking, onClick = {
                                        rpcChecking = true
                                        rpcHealth.clear()
                                        scope.launch {
                                            try {
                                                EvmScanner.chains.forEach { chain ->
                                                    EvmScanner.checkRpc(chain).forEach { rpcHealth.add("${chain.name}: $it") }
                                                }
                                            } finally { rpcChecking = false }
                                        }
                                    }, modifier = Modifier.fillMaxWidth()) { Text(if (rpcChecking) "MEMERIKSA RPC…" else "UJI STATUS SEMUA RPC") }
                                    rpcHealth.forEach { result ->
                                        val ok = result.contains(":OK:")
                                        Text(result, color = if (ok) Green else Color(0xFFFF7777), fontSize = 10.sp)
                                    }
                                    Text("Aplikasi mencoba endpoint cadangan dan retry otomatis. Hasil tetap bergantung pada provider publik.", color = Muted, fontSize = 11.sp)
                                }
                            }
                        }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("RIWAYAT TRANSAKSI", color = White, fontWeight = FontWeight.Bold)
                                    if (txHistory.isEmpty()) Text("Belum ada transaksi tercatat.", color = Muted, fontSize = 11.sp)
                                    else txHistory.forEach { Text(it, color = Muted, fontSize = 10.sp) }
                                }
                            }
                        }
                        item { Text("Template claim hanya menyusun calldata. Verifikasi ABI, eligibility, dan proof resmi tetap wajib. Indexer pihak ketiga dan biometrik belum dikonfigurasi pada build ini.", color = Muted, fontSize = 12.sp) }
                    }
                }
                notice?.let { message ->
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF382B18))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(message, color = White, fontSize = 13.sp)
                                Text("TUTUP", color = Color(0xFFFFD166), modifier = Modifier.clickable { notice = null }, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (startupErrorDialog != null) {
        AlertDialog(
            onDismissRequest = { startupErrorDialog = null },
            title = { Text("Laporan kegagalan aplikasi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Aplikasi menemukan kegagalan pada sesi sebelumnya atau saat memuat data awal. Detail teknis:", fontSize = 12.sp)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(startupErrorDialog.orEmpty(), fontSize = 10.sp, lineHeight = 14.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { startupErrorDialog = null }) { Text("TUTUP") } }
        )
    }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false; pendingKeystoreUri = null },
            title = { Text("Konfirmasi import wallet") },
            text = { Text("Import akan mengganti wallet aktif pada aplikasi ini. Pastikan Anda memiliki backup wallet sebelumnya. Seed phrase dan kata sandi diproses lokal.") },
            confirmButton = {
                TextButton(enabled = !importBusy, onClick = {
                    confirmImport = false
                    importBusy = true
                    scope.launch {
                        try {
                            val importedAddress = withContext(Dispatchers.IO) {
                                if (importMode == "seed") LocalWallet.importMnemonic(context, importPassword, seedPhrase).address
                                else LocalWallet.importEncryptedKeystore(context, importPassword, pendingKeystoreUri
                                    ?: throw IllegalStateException("File keystore tidak dipilih."))
                            }
                            walletAddress = importedAddress
                            seedPhrase = ""
                            importPassword = ""
                            pendingKeystoreUri = null
                            notice = "Wallet berhasil diimpor dan divalidasi. Alamat aktif: $importedAddress"
                        } catch (e: Exception) {
                            notice = "Import gagal: ${e.message ?: "data wallet tidak valid"}"
                        } finally { importBusy = false }
                    }
                }) { Text("IMPORT / GANTI WALLET") }
            },
            dismissButton = { TextButton(onClick = { confirmImport = false; pendingKeystoreUri = null }) { Text("BATAL") } }
        )
    }

    if (mnemonicToShow != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Recovery phrase — verifikasi backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Alamat: ${walletAddressToShow.orEmpty()}", fontSize = 11.sp)
                    Text(mnemonicToShow.orEmpty(), fontWeight = FontWeight.Bold)
                    Text("Catat 12 kata ini secara offline. Untuk memastikan backup benar, masukkan kembali seluruh phrase di bawah. Jangan kirim kepada siapa pun.", color = Color(0xFFB45309), fontSize = 12.sp)
                    OutlinedTextField(
                        value = mnemonicConfirmation,
                        onValueChange = { mnemonicConfirmation = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Ketik ulang 12 kata recovery phrase") }
                    )
                    if (mnemonicConfirmation.isNotBlank() &&
                        mnemonicConfirmation.trim().lowercase().split(Regex("\\s+")).joinToString(" ") != mnemonicToShow.orEmpty()) {
                        Text("Phrase belum cocok.", color = Color(0xFFFF6B6B), fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = mnemonicConfirmation.trim().lowercase().split(Regex("\\s+")).joinToString(" ") == mnemonicToShow.orEmpty(),
                    onClick = {
                        mnemonicToShow = null
                        walletAddressToShow = null
                        mnemonicConfirmation = ""
                    }
                ) { Text("BACKUP SUDAH DIVERIFIKASI") }
            }
        )
    }
}

@Composable
private fun FlowCard(title: String, subtitle: String, panel: Color, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, color = White, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
            content()
        }
    }
}

@Composable
private fun FlowArrow() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Icon(Icons.Default.KeyboardArrowDown, null, tint = Muted, modifier = Modifier.size(34.dp)) }
}

@Composable
private fun StatusTile(label: String, count: String, tint: Color, panel: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(count, color = tint, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text(label, color = White, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun ScanResultCard(item: ScanItem, panel: Color, accent: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.45f))) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${item.name} (${item.symbol})", color = White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(item.chain, color = accent, fontSize = 11.sp)
            }
            Text("Saldo: ${item.balance} ${item.symbol}", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    item.isNative -> "SALDO BIASA — aset native wallet"
                    runCatching { BigDecimal(item.rawBalance).signum() > 0 }.getOrDefault(false) -> "SALDO BIASA — token berada di wallet; bukan klaim airdrop"
                    else -> "RIWAYAT TOKEN — saldo sekarang 0; hak klaim belum diketahui"
                },
                color = if (runCatching { BigDecimal(item.rawBalance).signum() > 0 }.getOrDefault(false)) Green else Color(0xFFFFC857),
                fontSize = 10.sp
            )
            Text(if (item.isNative) "Aset native jaringan" else "Kontrak: ${item.contract}", color = Muted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Diperiksa: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(item.scannedAt))}", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun EmptyResultsCard(panel: Color, accent: Color, message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.65f))) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Info, null, tint = accent)
                Text(message, color = White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Text("Belum ada saldo positif di aset yang diperiksa. Ini tidak membuktikan bahwa wallet tidak memiliki token lain.", color = Muted, fontSize = 12.sp)
        }
    }
}
