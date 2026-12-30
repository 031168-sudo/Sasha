package com.sasha.neoncity

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun GameScreen() {
    val state = remember { GameState() }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                if (state.started && !state.paused) state.update(dt)
                state.tick++
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF10151C))) {
        GameCanvas(state, Modifier.fillMaxSize())
        if (state.started) {
            GameHud(state)
            Controls(state)
            if (state.paused) PauseOverlay(state)
        } else {
            StartOverlay(state)
        }
    }
}

@Composable
private fun GameCanvas(state: GameState, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context -> GameSurfaceView(context, state) }
    )
}

@Composable
private fun GameHud(state: GameState) {
    val refresh = state.tick
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp)) {
            HudPanel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${state.money} ₽", color = Color(0xFFFFD54F), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(14.dp))
                    Text("Заказов: ${state.completed}", color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.width(12.dp))
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(Color(0x33FFFFFF)).clickable { state.pause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("II", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (state.wanted > 0) {
                Spacer(Modifier.height(6.dp))
                HudPanel {
                    Text("Розыск: ${"★".repeat(state.wanted)}", color = Color(0xFFFFB74D), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            HudPanel {
                Column(Modifier.widthIn(max = 300.dp)) {
                    Text("Задание", color = Color(0xFF7CF2B0), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(state.objective, color = Color.White, fontSize = 14.sp)
                    val meters = if (refresh >= 0) (state.distanceToMission() * UNIT_TO_METERS).toInt() else 0
                    Text("До метки: $meters м", color = Color(0xFFB8C4D0), fontSize = 12.sp)
                }
            }
        }
        if (state.notice.isNotEmpty()) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 54.dp, start = 16.dp, end = 16.dp)) {
                Box(
                    Modifier
                        .background(Color(0xDD0E1A14), RoundedCornerShape(14.dp))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(
                        state.notice,
                        color = Color(0xFF8CFFB4),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Minimap(state, Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 14.dp).size(104.dp))
        if (state.inCar) {
            val car = state.currentVehicle
            val kmh = if (car != null) (abs(car.speed) * UNIT_TO_METERS * 3.6f).toInt() else 0
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)
                    .background(Color(0xB30B1118), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 7.dp)
            ) {
                Text("$kmh км/ч", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HudPanel(content: @Composable () -> Unit) {
    Box(
        Modifier.background(Color(0xB30B1118), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        content()
    }
}

@Composable
private fun Minimap(state: GameState, modifier: Modifier = Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xD90B1118))) {
        state.tick
        val pad = 8f
        val mapSize = size.minDimension - pad * 2f
        val scale = mapSize / WORLD_W
        val ox = (size.width - mapSize) / 2f + pad
        val oy = (size.height - mapSize) / 2f + pad
        fun toMap(x: Float, y: Float) = Offset(ox + x * scale, oy + y * scale)
        val roadStroke = ROAD_HALF * 2f * scale
        for (i in 0..GRID_X) {
            val x = ox + i * CELL * scale
            drawLine(Color(0xFF3C4652), Offset(x, oy), Offset(x, oy + mapSize), roadStroke)
        }
        for (j in 0..GRID_Y) {
            val y = oy + j * CELL * scale
            drawLine(Color(0xFF3C4652), Offset(ox, y), Offset(ox + mapSize, y), roadStroke)
        }
        val mc = if (state.missionRequiresCar) Color(0xFFFFB300) else Color(0xFF32E676)
        drawCircle(mc, 5.5f, toMap(state.missionX, state.missionY))
        for (v in state.vehicles) {
            if (v.ai) drawCircle(Color(0x994DD0E1), 1.7f, toMap(v.x, v.y))
        }
        drawCircle(Color.White, 5.5f, toMap(state.camX(), state.camY()))
        drawCircle(Color(0xFF37C8FF), 3.6f, toMap(state.camX(), state.camY()))
        drawRoundRect(
            Color(0xFF546170),
            Offset(1.5f, 1.5f),
            Size(size.width - 3f, size.height - 3f),
            CornerRadius(15f, 15f),
            style = Stroke(2f)
        )
    }
}

@Composable
private fun Controls(state: GameState) {
    Box(Modifier.fillMaxSize()) {
        Joystick(state, Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 18.dp).size(170.dp))
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val label: String
            val active: Boolean
            val bg: Color
            when {
                state.inCar -> {
                    label = "Выйти"
                    active = true
                    bg = Color(0xCCD9534F)
                }
                state.nearCar -> {
                    label = "Сесть"
                    active = true
                    bg = Color(0xCC2E9E5B)
                }
                else -> {
                    label = "Машина"
                    active = false
                    bg = Color(0x661A222C)
                }
            }
            FireButton(state)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(bg).clickable(enabled = active) { state.toggleVehicle() },
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            val hint = when {
                state.inCar -> "Джойстик: газ и руль"
                state.nearCar -> "Нажмите, чтобы сесть"
                else -> "Найдите машину рядом"
            }
            Text(hint, color = Color(0xE6FFFFFF), fontSize = 10.sp)
        }
    }
}

@Composable
private fun FireButton(state: GameState, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(80.dp)
            .clip(CircleShape)
            .background(Color(0xCCE65100))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        state.firing = true
                        tryAwaitRelease()
                        state.firing = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text("Огонь", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Joystick(state: GameState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val maxR = with(density) { 56.dp.toPx() }
    var knob by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    fun updateKnob(k: Offset) {
        val len = k.getDistance()
        val clamped = if (len > maxR) k * (maxR / len) else k
        knob = clamped
        state.moveX = clamped.x / maxR
        state.moveY = clamped.y / maxR
    }

    Box(
        modifier
            .onSizeChanged { boxSize = it }
            .pointerInput(maxR) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                        updateKnob(offset - center)
                    },
                    onDrag = { _, dragAmount ->
                        updateKnob(knob + dragAmount)
                    },
                    onDragEnd = {
                        knob = Offset.Zero
                        state.moveX = 0f
                        state.moveY = 0f
                    },
                    onDragCancel = {
                        knob = Offset.Zero
                        state.moveX = 0f
                        state.moveY = 0f
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - 4f
            drawCircle(Color(0x55101820), radius = r, center = c)
            drawCircle(Color(0x80FFFFFF), radius = r, center = c, style = Stroke(width = 3f))
            drawCircle(Color(0x5537C8FF), radius = maxR, center = c, style = Stroke(width = 2f))
            val kp = c + knob
            drawCircle(Color(0xAA000000), radius = r * 0.42f, center = kp + Offset(2f, 3f))
            drawCircle(Color.White, radius = r * 0.42f, center = kp)
            drawCircle(Color(0xFF37C8FF), radius = r * 0.26f, center = kp)
        }
    }
}

@Composable
private fun StartOverlay(state: GameState) {
    Box(
        Modifier.fillMaxSize().background(Color(0xEE0B1118)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("НЕОН-СИТИ", color = Color(0xFF37C8FF), fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
            Text("Объёмный 3D-город • Русская версия • 0+", color = Color(0xFFB8C4D0), fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                "Доставляйте заказы и подвозите пассажиров. Ищите метку, садитесь в машину и следите за картой. Есть бластер: полицейские машины можно обезвредить — без крови, мата и пострадавших.",
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Левый джойстик — движение и руль. «Огонь» — выстрел (на пешей прогулке есть автонаведение на полицейскую машину). Кнопка справа — сесть в машину или выйти. «II» — пауза.",
                color = Color(0xFFB8C4D0),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { state.start() },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E5B)),
                contentPadding = PaddingValues(horizontal = 36.dp, vertical = 12.dp)
            ) {
                Text("Начать игру", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PauseOverlay(state: GameState) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC0B1118))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Пауза", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { state.resume() },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E5B))
            ) {
                Text("Продолжить", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { state.restart() },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF37474F))
            ) {
                Text("Начать заново", color = Color.White, fontSize = 15.sp)
            }
        }
    }
}
