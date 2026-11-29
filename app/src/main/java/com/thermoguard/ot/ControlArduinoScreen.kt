package com.thermoguard.ot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ControlArduinoScreen(
    bleManager: BleArduinoManager,
    offlineManager: OfflineStorageManager,
    onSolicitarPermisos: () -> Unit,
    onVolverClick: () -> Unit
) {
    val estado by bleManager.estado.collectAsState()
    val temperatura by bleManager.temperatura.collectAsState()
    val log by bleManager.ultimoLog.collectAsState()
    val pendientes by offlineManager.pendientesCount.collectAsState()
    val estadoSync by offlineManager.estadoSync.collectAsState()

    var releEncendido by remember { mutableStateOf(false) }
    var buzzerEncendido by remember { mutableStateOf(false) }

    // Paleta industrial de ThermoGuard OT
    val fondo = Color(0xFF0D1014)
    val superficie = Color(0xFF151A1F)
    val borde = Color(0xFF2A333C)
    val textoPrimario = Color(0xFFE8ECEF)
    val textoSecundario = Color(0xFF8E979E)
    val azul = Color(0xFF1E88E5)
    val cian = Color(0xFF22C7E8)
    val rojo = Color(0xFFE62117)
    val verde = Color(0xFF2ECC71)
    val amarillo = Color(0xFFF1C40F)

    val colorEstado = when (estado) {
        EstadoConexion.CONECTADO -> verde
        EstadoConexion.ESCANEANDO -> cian
        EstadoConexion.RECONECTANDO -> amarillo
        EstadoConexion.CONTINGENCIA -> rojo
        EstadoConexion.DESCONECTADO -> textoSecundario
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(fondo)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Encabezado
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(verde)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Arduino UNO R4", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = textoPrimario)
                Text("Enlace BLE · Sensores y actuadores", fontSize = 12.sp, color = textoSecundario)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colorEstado.copy(alpha = 0.12f))
                    .border(1.dp, colorEstado.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colorEstado))
                Spacer(modifier = Modifier.width(6.dp))
                Text(estado.name, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colorEstado)
            }
        }

        // Tarjeta de Conexión, Reconexión Automática y Contingencia
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = superficie),
            border = BorderStroke(1.dp, colorEstado.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Estado del enlace", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textoSecundario)
                Text(log, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = textoPrimario)

                if (estado == EstadoConexion.CONTINGENCIA) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1412)),
                        border = BorderStroke(1.dp, rojo),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Plan de contingencia activo: el Arduino UNO R4 mantiene la alarma local autónoma (LED rojo y buzzer). Verifica alimentación y distancia.",
                            fontSize = 12.sp,
                            color = Color(0xFFFFB4AE),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onSolicitarPermisos,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = azul, contentColor = Color.White)
                    ) {
                        Text("Conectar R4", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { bleManager.desconectar() },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, borde),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = textoPrimario)
                    ) {
                        Text("Desconectar", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // PASO 3: Sensor de Temperatura y Ahorro de Batería
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = superficie),
            border = BorderStroke(1.dp, borde)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Lectura del sensor (Paso 3)", fontSize = 12.sp, color = textoSecundario)
                Text(
                    text = temperatura,
                    fontSize = 52.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = cian
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { bleManager.enviarComando(IoTProtocol.CMD_LEER_SENSOR) },
                        enabled = estado == EstadoConexion.CONECTADO,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = azul, contentColor = Color.White)
                    ) {
                        Text("Leer ahora")
                    }
                    OutlinedButton(
                        onClick = { bleManager.enviarComando(IoTProtocol.CMD_MODO_AHORRO) },
                        enabled = estado == EstadoConexion.CONECTADO,
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, cian.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = cian)
                    ) {
                        Text("Modo ahorro")
                    }
                }
            }
        }

        // PASO 4: Control Remoto de Actuadores
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = superficie),
            border = BorderStroke(1.dp, borde)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Control de actuadores (Paso 4)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textoSecundario)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Relé Refrigeración", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = textoPrimario)
                        Text("Pin D7 · Enfriamiento remoto", fontSize = 11.sp, color = textoSecundario)
                    }
                    Switch(
                        checked = releEncendido,
                        enabled = estado == EstadoConexion.CONECTADO,
                        onCheckedChange = { activo ->
                            releEncendido = activo
                            val cmd = if (activo) IoTProtocol.CMD_RELE_ON else IoTProtocol.CMD_RELE_OFF
                            bleManager.enviarComando(cmd)
                        }
                    )
                }

                HorizontalDivider(color = borde)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Alarma Buzzer", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = textoPrimario)
                        Text("Pin D6 · Alerta sonora física", fontSize = 11.sp, color = textoSecundario)
                    }
                    Switch(
                        checked = buzzerEncendido,
                        enabled = estado == EstadoConexion.CONECTADO,
                        onCheckedChange = { activo ->
                            buzzerEncendido = activo
                            val cmd = if (activo) IoTProtocol.CMD_BUZZER_ON else IoTProtocol.CMD_BUZZER_OFF
                            bleManager.enviarComando(cmd)
                        }
                    )
                }
            }
        }

        // PASOS 5 Y 6: Respaldo Offline + Seguridad ISO/IEC 27000
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = superficie),
            border = BorderStroke(1.dp, if (pendientes > 0) amarillo.copy(alpha = 0.6f) else borde)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Seguridad y respaldo (Pasos 5 y 6)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textoSecundario
                )
                Text(
                    text = if (IoTProtocol.USAR_CIFRADO) "ISO/IEC 27000: AES-128 + Checksum XOR activo"
                    else "Integridad: Checksum XOR activo",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = verde
                )
                Text(
                    text = estadoSync,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (pendientes > 0) amarillo else textoPrimario
                )
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { offlineManager.sincronizarPendientes() },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, azul.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = cian)
                ) {
                    Text(
                        text = if (pendientes > 0) "Sincronizar $pendientes pendientes con Firebase"
                        else "Verificar sincronización Firebase",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        OutlinedButton(
            onClick = onVolverClick,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, borde),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = textoSecundario)
        ) {
            Text("Regresar (desconectar R4)", fontWeight = FontWeight.SemiBold)
        }
    }
}