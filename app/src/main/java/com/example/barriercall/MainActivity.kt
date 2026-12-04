package com.example.barriercall

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

private val Bg = Color(0xFF0F1420)
private val CardBg = Color(0xFF181F2E)
private val Brand = Color(0xFF4C7DF0)
private val OnBrand = Color.White

class MainActivity : ComponentActivity() {

    private val barriers = mutableStateListOf<Barrier>()
    private var editTarget: Barrier? = null
    private val showForm = mutableStateOf(false)
    private val pendingCall = mutableStateOf<Barrier?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        barriers.addAll(BarrierStore.load(this))
        setContent { Root() }
    }

    private fun save() = BarrierStore.save(this, barriers.toList())

    // ================= UI =================

    @Composable
    private fun Root() {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(Brush.verticalGradient(listOf(Brand, Color(0xFF3A61D6))))
                ) {
                    Column(Modifier.padding(start = 24.dp, top = 30.dp)) {
                        Text("Шлагбаум", fontSize = 26.sp, color = OnBrand)
                        Text(
                            "Звонок по кнопке + автозвонок при подходе",
                            fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Icon(
                        Icons.Filled.Radar, null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 24.dp, top = 30.dp)
                    )
                }

                if (barriers.isEmpty()) EmptyState()

                LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    items(barriers, key = { it.id }) { b ->
                        BarrierCard(b)
                        Spacer(Modifier.height(12.dp))
                    }
                }

                Button(
                    onClick = { editTarget = null; showForm.value = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    Icon(Icons.Filled.Add, null, tint = OnBrand)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить шлагбаум", fontSize = 17.sp, color = OnBrand)
                }
            }

            StartupPermissions()
            PermissionRequest()
            if (showForm.value) BarrierForm(editTarget)
        }
    }

    @Composable
    private fun EmptyState() {
        Column(
            Modifier.fillMaxWidth().padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(88.dp).background(Brand.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Call, null, tint = Brand, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Пока нет шлагбаумов", color = Color.White, fontSize = 18.sp)
            Text(
                "Нажмите «Добавить шлагбаум» и введите\nимя, адрес и телефон для открытия.\n" +
                "Чтобы включить автозвонок при подходе,\nзадайте координаты в форме добавления.",
                color = Color(0xFF8B93A5), fontSize = 13.sp, textAlign = TextAlign.Center
            )
        }
    }

    @Composable
    private fun BarrierCard(b: Barrier) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardBg),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = Brand, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(b.name, color = Color.White, fontSize = 18.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(b.address, color = Color(0xFF9AA1B2), fontSize = 13.sp)
                Text(b.phone, color = Color(0xFFB7BDCB), fontSize = 13.sp)
                if (b.autoEnabled) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Автозвонок: " +
                            (if (b.hasCoords()) "радиус ${b.triggerMeters} м, задержка ${b.delaySeconds} с"
                             else "не заданы координаты"),
                        color = if (b.hasCoords()) Color(0xFF6FCF7E) else Color(0xFFE0B14E),
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = { openBarrier(b) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    Icon(Icons.Filled.Call, null, tint = OnBrand, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Позвонить и открыть", color = OnBrand, fontSize = 15.sp)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = { editTarget = b; showForm.value = true }) {
                        Icon(Icons.Filled.Edit, "Изменить", tint = Color(0xFF8B93A5))
                    }
                    IconButton(onClick = {
                        barriers.remove(b); save()
                    }) {
                        Icon(Icons.Filled.Delete, "Удалить", tint = Color(0xFFE05454))
                    }
                }
            }
        }
    }

    // Форма добавления/редактирования
    @Composable
    private fun BarrierForm(target: Barrier?) {
        val name = mutableStateOf(target?.name ?: "")
        val addr = mutableStateOf(target?.address ?: "")
        val phone = mutableStateOf(target?.phone ?: "")
        val trigger = mutableStateOf(target?.triggerMeters?.toString() ?: "50")
        val delay = mutableStateOf(target?.delaySeconds?.toString() ?: "10")
        val auto = mutableStateOf(target?.autoEnabled ?: false)
        val coords = mutableStateOf(target?.lat?.let { Pair(it, target?.lng ?: 0.0) } ?: Pair(0.0, 0.0))
        val locPermLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { granted ->
            if (granted.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false) ||
                granted.getOrDefault(Manifest.permission.ACCESS_COARSE_LOCATION, false)) {
                coords.value = captureCurrentCoords()
            }
        }

        val ctx = this@MainActivity

        AlertDialog(
            onDismissRequest = { showForm.value = false },
            containerColor = CardBg,
            title = {
                Text(if (target == null) "Новый шлагбаум" else "Изменить шлагбаум", color = Color.White)
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LabeledField("Название", name)
                    LabeledField("Адрес", addr)
                    LabeledField("Телефон для открытия", phone)
                    Spacer(Modifier.height(6.dp))
                    // Автозвонок
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Автозвонок при подходе", color = Color.White, fontSize = 14.sp)
                        Spacer(Modifier.weight(1f))
                        Switch(checked = auto.value, onCheckedChange = { auto.value = it })
                    }
                    if (auto.value) {
                        NumField("Расстояние срабатывания, м", trigger)
                        NumField("Задержка перед звонком, с", delay)
                        OutlinedButton(
                            onClick = {
                                locPermLauncher.launch(arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Brand.copy(alpha = 0.2f))
                        ) {
                            Icon(Icons.Filled.LocationOn, null, tint = Brand, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (coords.value.first != 0.0 || coords.value.second != 0.0)
                                    "Координаты: %.5f, %.5f".format(coords.value.first, coords.value.second)
                                else "Захватить координаты шлагбаума",
                                color = if (coords.value.first != 0.0) Color(0xFF6FCF7E) else Color.White,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.value.isNotBlank() && phone.value.isNotBlank()) {
                        val trig = trigger.value.toIntOrNull() ?: 50
                        val dly = delay.value.toIntOrNull() ?: 10
                        if (target != null) {
                            val i = barriers.indexOfFirst { it.id == target.id }
                            if (i >= 0) barriers[i] = Barrier(
                                target.id, name.value, addr.value, phone.value,
                                coords.value.first, coords.value.second,
                                trig, dly, auto.value
                            )
                        } else {
                            barriers.add(Barrier(
                                System.currentTimeMillis(), name.value, addr.value, phone.value,
                                coords.value.first, coords.value.second,
                                trig, dly, auto.value
                            ))
                        }
                        save()
                        showForm.value = false
                    }
                }) { Text("Сохранить", color = Brand) }
            },
            dismissButton = {
                TextButton(onClick = { showForm.value = false }) {
                    Text("Отмена", color = Color(0xFF8B93A5))
                }
            }
        )
    }

    @Composable
    private fun LabeledField(label: String, state: MutableState<String>) {
        Text(label, color = Color(0xFF8B93A5), fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        TextField(
            value = state.value,
            onValueChange = { state.value = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF202738),
                unfocusedContainerColor = Color(0xFF202738),
                focusedIndicatorColor = Brand,
                unfocusedIndicatorColor = Color.Transparent
            ),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(10.dp))
    }

    @Composable
    private fun NumField(label: String, state: MutableState<String>) {
        Text(label, color = Color(0xFF8B93A5), fontSize = 12.sp)
        TextField(
            value = state.value,
            onValueChange = { st -> state.value = st.filter { it.isDigit() } },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF202738),
                unfocusedContainerColor = Color(0xFF202738),
                focusedIndicatorColor = Brand,
                unfocusedIndicatorColor = Color.Transparent
            ),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(8.dp))
    }

    // ================= Разрешения =================

    @Composable
    private fun StartupPermissions() {
        val callPerm = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { _ -> }
        val hasLoc = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { granted ->
            val ok = granted.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false) ||
                     granted.getOrDefault(Manifest.permission.ACCESS_COARSE_LOCATION, false)
            if (ok) {
                BarrierLocationService.start(this@MainActivity)
                if (checkSelfPermission(Manifest.permission.CALL_PHONE)
                        != PackageManager.PERMISSION_GRANTED)
                    callPerm.launch(Manifest.permission.CALL_PHONE)
            }
        }
        val notif = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { _ -> hasLoc.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION)) }

        LaunchedEffect(Unit) {
            val needNotif = (android.os.Build.VERSION.SDK_INT >= 33) &&
                (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)
            if (needNotif) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
            else hasLoc.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    // Звонок по кнопке
    private fun openBarrier(b: Barrier) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED) {
            directCall(b)
        } else {
            pendingCall.value = b  // запрос разрешения и звонок сделает PermissionRequest()
        }
    }

    @Composable
    private fun PermissionRequest() {
        val target = pendingCall.value
        if (target == null) return
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            pendingCall.value = null
            if (granted) directCall(target)
        }
        LaunchedEffect(target) { launcher.launch(Manifest.permission.CALL_PHONE) }
    }

    // ================= Звонок =================

    private fun directCall(b: Barrier) {
        try {
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + b.dialable())))
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(b.dialable()))))
        }
    }

    // Текущая позиция (быстрая, из кэша провайдеров)
    private fun captureCurrentCoords(): Pair<Double, Double> {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return Pair(0.0, 0.0)
        val lm = getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
        var best: Location? = null
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.accuracy < best.accuracy) best = l
            } catch (e: Exception) { }
        }
        val l = best ?: return Pair(0.0, 0.0)
        return Pair(l.latitude, l.longitude)
    }
}
