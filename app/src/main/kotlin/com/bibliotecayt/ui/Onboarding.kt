package com.bibliotecayt.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.*

/** Estado del asistente de bienvenida. No bloquea nada: es una tarjeta abajo y la app real queda visible detrás. */
object OnboardingUi {
    var open by mutableStateOf(false)
    var step by mutableIntStateOf(0)

    fun start() { step = 0; open = true }
    fun finish() { open = false; App.settings.onboardDone = true }   // vale para «terminar» y para «saltar»
}

@Composable
fun BoxScope.OnboardingHost() {
    val s = App.settings
    LaunchedEffect(Unit) { if (!s.onboardDone) OnboardingUi.start() }
    if (!OnboardingUi.open) return
    val steps = remember(s.navStyle, s.playerMode) { onboardingSteps(s.navStyle == "classic", s.playerMode != "tab") }
    val i = OnboardingUi.step.coerceIn(0, steps.size - 1)
    val st = steps[i]
    // se muestra la pantalla real que se está explicando
    LaunchedEffect(i) { st.tabKey?.let { Nav.goTo(it) } }
    Card(
        Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = 96.dp).fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(8.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1} de ${steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { OnboardingUi.finish() }) { Text("Saltar") }
            }
            Text(st.title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(st.text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                repeat(steps.size) { k ->
                    Box(Modifier.padding(end = 5.dp).size(if (k == i) 9.dp else 6.dp).clip(CircleShape)
                        .background(if (k == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                }
                Spacer(Modifier.weight(1f))
                if (i > 0) TextButton(onClick = { OnboardingUi.step = onbBack(i) }) { Text("Atrás") }
                Button(onClick = {
                    val n = onbNext(i, steps.size)
                    if (n >= steps.size) OnboardingUi.finish() else OnboardingUi.step = n
                }) { Text(if (i == steps.size - 1) "Empezar" else "Siguiente") }
            }
        }
    }
}
