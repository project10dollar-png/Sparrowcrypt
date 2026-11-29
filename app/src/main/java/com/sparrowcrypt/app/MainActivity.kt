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
        setContent { SparrowcryptApp() }
    }
}

private enum class Page { SCAN, RESULTS, WALLET, SETTINGS }

@Composable
private fun SparrowcryptApp() {
    var page by remember { mutableStateOf(Page.SCAN) }
    var purpleTheme by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var resultSort by remember { mutableStateOf("Terbaru") }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val bg = if (purpleTheme) PurpleBg else Black
    val panel = if (purpleTheme) PanelPurple else PanelBlack
    val accent = if (purpleTheme) Lavender else Green

    MaterialTheme(colorScheme = darkColorScheme(
        background = bg, surface = panel, primary = accent,
        onBackground = White, onSurface = White, secondary = Lavender
    )) {
        Scaffold(
            containerColor = bg,
            bottomBar = {
                NavigationBar(containerColor = panel, contentColor = White) {
                    NavigationBarItem(page == Page.SCAN, { page = Page.SCAN },
                        icon = { Icon(Icons.Default.Radar, null) }, label = { Text("Scan") })
                    NavigationBarItem(page == Page.RESULTS, { page = Page.RESULTS },
                        icon = { Icon(Icons.Default.FactCheck, null) }, label = { Text("Results") })
                    NavigationBarItem(page == Page.WALLET, { page = Page.WALLET },
                        icon = { Icon(Icons.Default.AccountBalanceWallet, null) }, label = { Text("Wallet") })
                    NavigationBarItem(page == Page.SETTINGS, { page = Page.SETTINGS },
                        icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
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
                        Text("TOKEN RECOVERY SCANNER", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                    }
                }
                when (page) {
                    Page.SCAN -> {
                        item {
                            FlowCard("Global Blockchain Scanner", "Memindai jaringan dan smart contract", panel) {
                                Text("Status: siap dipindai", color = Muted, fontSize = 13.sp)
                                Button(
                                    onClick = { notice = "Pemindai blockchain belum terhubung. Belum ada hasil jaringan nyata yang dapat ditampilkan." },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("MULAI PEMINDAIAN", color = Black, fontWeight = FontWeight.Bold) }
                            }
                        }
                        item { FlowArrow() }
                        item {
                            FlowCard("Eligibility & Recovery Checker", "Memeriksa hak klaim dan kelayakan", panel) {
                                Text("Memilah klaim publik yang sah, hak recovery terverifikasi, dan aset yang tidak dapat dipulihkan.", color = Muted, fontSize = 13.sp)
                            }
                        }
                        item { FlowArrow() }
                        item {
                            FlowCard("Claim / Recovery Engine", "Simulasi, estimasi gas, dan persetujuan transaksi", panel) {
                                Text("Transaksi diperiksa terlebih dahulu. Tidak ada klaim atau transfer tanpa persetujuan pengguna.", color = Muted, fontSize = 13.sp)
                            }
                        }
                        item { FlowArrow() }
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { page = Page.WALLET },
                                colors = CardDefaults.cardColors(containerColor = bg),
                                shape = RoundedCornerShape(18.dp),
                                border = androidx.compose.foundation.BorderStroke(1.5.dp, accent)
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Icon(Icons.Default.AccountBalanceWallet, null, tint = accent, modifier = Modifier.size(36.dp))
                                    Text("Recovery Wallet", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                    Text("Menampung token yang berhasil dipulihkan", color = Muted, fontSize = 14.sp)
                                    Text("BUKA WALLET", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item {
                            OutlinedButton(onClick = { page = Page.RESULTS }, modifier = Modifier.fillMaxWidth()) {
                                Text("LIHAT HASIL PEMINDAIAN")
                            }
                        }
                    }
                    Page.RESULTS -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("HASIL PEMINDAIAN", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                Text("Token yang ditemukan akan dikelompokkan berdasarkan status recovery.", color = Muted, fontSize = 13.sp)
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    StatusTile("Recoverable", "0", Green, panel, Modifier.weight(1f))
                                    StatusTile("Needs authorization", "0", Color(0xFFFFC857), panel, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    StatusTile("Pending", "0", Color(0xFF70B7FF), panel, Modifier.weight(1f))
                                    StatusTile("Not recoverable", "0", Color(0xFFFF7777), panel, Modifier.weight(1f))
                                }
                            }
                        }
                        item {
                            Text("URUTKAN HASIL", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Box {
                                OutlinedButton(
                                    onClick = { sortMenuExpanded = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Sort, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Urutan: $resultSort")
                                    Spacer(Modifier.weight(1f))
                                    Icon(Icons.Default.ArrowDropDown, null)
                                }
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    listOf(
                                        "Saldo terbesar",
                                        "Saldo terkecil",
                                        "Terbaru",
                                        "Terlama"
                                    ).forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(option) },
                                            onClick = {
                                                resultSort = option
                                                sortMenuExpanded = false
                                            },
                                            leadingIcon = {
                                                if (resultSort == option) Icon(Icons.Default.Check, null)
                                            }
                                        )
                                    }
                                }
                            }
                            Text(
                                when (resultSort) {
                                    "Saldo terbesar" -> "Token dengan jumlah saldo/estimasi nilai tertinggi ditampilkan lebih dahulu."
                                    "Saldo terkecil" -> "Token dengan jumlah saldo/estimasi nilai terendah ditampilkan lebih dahulu."
                                    "Terlama" -> "Hasil pemindaian paling lama ditampilkan lebih dahulu."
                                    else -> "Hasil pemindaian paling baru ditampilkan lebih dahulu."
                                },
                                color = Muted, fontSize = 12.sp
                            )
                        }
                        item {
                            Text("DAPAT DIPULIHKAN", color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                        item { EmptyResultsCard(panel, accent) }
                        item {
                            Text("Setiap hasil nyata nantinya menampilkan nama token, jaringan, alamat kontrak, jumlah yang dapat diklaim, estimasi gas, bukti kelayakan, dan tombol Detail / Claim.", color = Muted, fontSize = 12.sp)
                        }
                    }
                    Page.WALLET -> {
                        item { Text("RECOVERY WALLET", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold) }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Default.AccountBalanceWallet, null, tint = accent, modifier = Modifier.size(40.dp))
                                    Text("Wallet belum dibuat", color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                    Text("Wallet akan dibuat di perangkat. Private key dan recovery phrase tetap lokal serta terenkripsi.", color = Muted)
                                    Text("Alamat wallet akan tampil di sini setelah pembuatan wallet aman tersedia.", color = Muted, fontSize = 12.sp)
                                    Button(onClick = {
                                        notice = "Pembuatan wallet belum diaktifkan. Modul seed phrase, enkripsi Android Keystore, dan pemulihan wallet harus diselesaikan lebih dahulu."
                                    }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                                        Text("BUAT WALLET", color = Black, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        item {
                            Text("Token yang berhasil diklaim akan masuk ke wallet ini. Pengiriman ke exchange harus memeriksa jaringan dan alamat deposit yang benar.", color = Muted, fontSize = 13.sp)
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
                        item { Text("Pengaturan jaringan, batas biaya gas, dan mode persetujuan klaim akan ditambahkan bersama backend scanner.", color = Muted, fontSize = 13.sp) }
                    }
                }
                if (notice != null) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF382B18))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(notice!!, color = White, fontSize = 13.sp)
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
private fun FlowCard(title: String, subtitle: String, panel: Color, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = panel),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp),
            content = {
                Text(title, color = White, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Muted, fontSize = 15.sp, lineHeight = 20.sp)
                content()
            }
        )
    }
}

@Composable
private fun FlowArrow() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.KeyboardArrowDown, null, tint = Muted, modifier = Modifier.size(34.dp))
    }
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
private fun EmptyResultsCard(panel: Color, accent: Color) {
    Card(
        colors = CardDefaults.cardColors(containerColor = panel),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.65f))
    ) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Verified, null, tint = accent)
                Text("Belum ada token terverifikasi", color = White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Text("Nama token: —", color = Muted, fontSize = 13.sp)
            Text("Jaringan: —     Jumlah klaim: —", color = Muted, fontSize = 13.sp)
            Text("Alamat kontrak: —", color = Muted, fontSize = 12.sp)
            Text("Estimasi gas: menunggu simulasi", color = Muted, fontSize = 12.sp)
            Text("Bukti kelayakan: belum tersedia", color = Muted, fontSize = 12.sp)
            OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                Text("DETAIL / CLAIM")
            }
            Text("Kartu ini adalah format hasil, bukan token sungguhan atau hasil scan.", color = Muted, fontSize = 11.sp)
        }
    }
}
