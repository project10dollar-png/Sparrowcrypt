package com.sparrowcrypt.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Black = Color(0xFF08080B)
private val Panel = Color(0xFF202027)
private val Purple = Color(0xFF8B5CF6)
private val Green = Color(0xFF16C784)
private val Muted = Color(0xFFAAA9B3)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SparrowcryptApp() }
    }
}

private enum class Page { SCAN, RESULTS, WALLET, SETTINGS }

@Composable
private fun SparrowcryptApp() {
    var page by remember { mutableStateOf(Page.SCAN) }
    var purpleTheme by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val bg = if (purpleTheme) Color(0xFF100A1E) else Black
    val panel = if (purpleTheme) Color(0xFF281B3D) else Panel
    val accent = if (purpleTheme) Color(0xFFB18CFF) else Green

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = bg, surface = panel, primary = accent,
            onBackground = Color.White, onSurface = Color.White,
            secondary = Purple
        )
    ) {
        Scaffold(
            containerColor = bg,
            bottomBar = {
                NavigationBar(containerColor = panel, contentColor = Color.White) {
                    NavigationBarItem(selected = page == Page.SCAN, onClick = { page = Page.SCAN },
                        icon = { Icon(Icons.Default.Search, null) }, label = { Text("Scan") })
                    NavigationBarItem(selected = page == Page.RESULTS, onClick = { page = Page.RESULTS },
                        icon = { Icon(Icons.Default.Search, null) }, label = { Text("Results") })
                    NavigationBarItem(selected = page == Page.WALLET, onClick = { page = Page.WALLET },
                        icon = { Icon(Icons.Default.AccountBalanceWallet, null) }, label = { Text("Wallet") })
                    NavigationBarItem(selected = page == Page.SETTINGS, onClick = { page = Page.SETTINGS },
                        icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
                }
            },
            snackbarHost = { SnackbarHost(remember { SnackbarHostState() }) }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().background(bg).padding(padding),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("SPARROWCRYPT", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("TOKEN RECOVERY SCANNER", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                    }
                }
                when (page) {
                    Page.SCAN -> {
                        item { SectionCard("Global Blockchain Scanner", "Memindai jaringan dan smart contract", Icons.Default.Public, panel, accent) {
                            Text("Belum ada pemindaian aktif.", color = Muted, fontSize = 13.sp)
                            Button(onClick = { notice = "Scanner blockchain belum terhubung. Tidak ada hasil simulasi yang ditampilkan sebagai temuan nyata." },
                                modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                                Text("MULAI PEMINDAIAN", color = Black, fontWeight = FontWeight.Bold)
                            }
                        } }
                        item { SectionCard("Eligibility & Recovery Checker", "Memeriksa hak klaim dan kelayakan", Icons.Default.VerifiedUser, panel, accent) {
                            Text("Hanya klaim publik yang sah atau aset dengan hak pemulihan terverifikasi yang akan lolos.", color = Muted, fontSize = 13.sp)
                        } }
                        item { SectionCard("Claim / Recovery Engine", "Simulasi, estimasi gas, dan persetujuan transaksi", Icons.Default.Bolt, panel, accent) {
                            Text("Setiap transaksi wajib disimulasikan dan disetujui sebelum ditandatangani.", color = Muted, fontSize = 13.sp)
                        } }
                        item { SectionCard("Recovery Wallet", "Menampung token yang berhasil dipulihkan", Icons.Default.AccountBalanceWallet, panel, accent) {
                            Text("Wallet belum dibuat. Buat wallet lokal setelah modul penyimpanan kunci aman tersedia.", color = Muted, fontSize = 13.sp)
                            OutlinedButton(onClick = { page = Page.WALLET }, modifier = Modifier.fillMaxWidth()) { Text("BUKA WALLET") }
                        } }
                    }
                    Page.RESULTS -> {
                        item { Text("HASIL PEMINDAIAN", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        item { StatusTile("Recoverable", "0", Green, panel) }
                        item { StatusTile("Needs authorization", "0", Color(0xFFF4C542), panel) }
                        item { StatusTile("Pending", "0", Color(0xFF60A5FA), panel) }
                        item { StatusTile("Not recoverable", "0", Color(0xFFF87171), panel) }
                        item { Text("Belum ada data hasil scan. Angka nol bukan hasil pemindaian blockchain.", color = Muted, fontSize = 13.sp) }
                    }
                    Page.WALLET -> {
                        item { Text("RECOVERY WALLET", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Default.AccountBalanceWallet, null, tint = accent, modifier = Modifier.size(38.dp))
                                    Text("Wallet belum dibuat", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Text("Alamat wallet akan dibuat di perangkat. Private key tidak boleh dikirim ke server.", color = Muted)
                                    Button(onClick = { notice = "Pembuatan wallet ditahan sampai implementasi seed phrase, enkripsi Android Keystore, dan backup selesai diaudit." },
                                        modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                                        Text("BUAT WALLET", color = Black, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    Page.SETTINGS -> {
                        item { Text("PENGATURAN", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel)) {
                                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Tema ungu", color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text("Matikan untuk tema hitam", color = Muted, fontSize = 12.sp)
                                    }
                                    Switch(checked = purpleTheme, onCheckedChange = { purpleTheme = it })
                                }
                            }
                        }
                        item { Text("Jaringan EVM dan batas biaya klaim akan tersedia setelah modul scanner dan transaksi selesai.", color = Muted) }
                    }
                }
                if (notice != null) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF332713))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(notice!!, color = Color.White, fontSize = 13.sp)
                                Text("TUTUP", color = Color(0xFFFFD166), modifier = Modifier.clickable { notice = null }, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                        panel: Color, accent: Color, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(30.dp))
            Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 14.sp)
            content()
        }
    }
}

@Composable
private fun StatusTile(label: String, count: String, tint: Color, panel: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(count, color = tint, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        }
    }
}
