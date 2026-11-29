package com.thermoguard.ot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore
import java.security.MessageDigest

object SeguridadAuth {
    // Genera hash SHA-256 (ISO/IEC 27000 - no exponer contraseñas en texto plano)
    fun sha256(texto: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    // Credenciales de respaldo offline (hasheadas) por si falla el Wi-Fi del laboratorio
    private val usuariosRespaldo = mapOf(
        "admin@thermoguard.cl" to sha256("Thermo2026!"),
        "operador@thermoguard.cl" to sha256("Frio2026!")
    )

    fun validarAcceso(
        correo: String,
        clave: String,
        onExito: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val correoLimpio = correo.trim().lowercase()
        val hashIngresado = sha256(clave)

        if (correoLimpio.isEmpty() || clave.isEmpty()) {
            onError("Ingresa tu correo y contraseña.")
            return
        }

        // 1. Intenta validar contra tu Firebase Firestore (colección "usuarios")
        val db = FirebaseFirestore.getInstance()
        db.collection("usuarios")
            .whereEqualTo("correo", correoLimpio)
            .limit(1)
            .get()
            .addOnSuccessListener { docs ->
                if (!docs.isEmpty) {
                    val hashGuardado = docs.documents[0].getString("passwordHash")
                    if (hashGuardado == hashIngresado) {
                        onExito(correoLimpio)
                    } else {
                        onError("Contraseña incorrecta.")
                    }
                } else {
                    // 2. Si aún no creas la colección "usuarios" en Firebase, usa el respaldo hasheado
                    if (usuariosRespaldo[correoLimpio] == hashIngresado) {
                        onExito(correoLimpio)
                    } else {
                        onError("Usuario o contraseña inválidos.")
                    }
                }
            }
            .addOnFailureListener {
                // 3. Contingencia offline si no hay Internet en el laboratorio
                if (usuariosRespaldo[correoLimpio] == hashIngresado) {
                    onExito(correoLimpio)
                } else {
                    onError("Sin conexión al servidor y credenciales no válidas.")
                }
            }
    }
}

@Composable
fun LoginScreen(onLoginExitoso: (String) -> Unit) {
    var correo by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(false) }

    val fondo = Color(0xFF0D1014)
    val superficie = Color(0xFF151A1F)
    val borde = Color(0xFF2A333C)
    val textoPrimario = Color(0xFFE8ECEF)
    val textoSecundario = Color(0xFF8E979E)
    val azul = Color(0xFF1E88E5)
    val cian = Color(0xFF22C7E8)
    val rojo = Color(0xFFE62117)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF151B21), fondo)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, borde, RoundedCornerShape(16.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_thermoguard),
                contentDescription = "Logo ThermoGuard OT",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(150.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "ACCESO AUTORIZADO · ISO/IEC 27000",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = cian,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(20.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = superficie),
            border = BorderStroke(1.dp, borde)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Iniciar sesión",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = textoPrimario
                )

                OutlinedTextField(
                    value = correo,
                    onValueChange = { correo = it; errorMsg = null },
                    label = { Text("Correo institucional / operador", color = textoSecundario) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = textoPrimario,
                        unfocusedTextColor = textoPrimario,
                        focusedBorderColor = cian,
                        unfocusedBorderColor = borde,
                        cursorColor = cian
                    )
                )

                OutlinedTextField(
                    value = clave,
                    onValueChange = { clave = it; errorMsg = null },
                    label = { Text("Contraseña", color = textoSecundario) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = textoPrimario,
                        unfocusedTextColor = textoPrimario,
                        focusedBorderColor = cian,
                        unfocusedBorderColor = borde,
                        cursorColor = cian
                    )
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = rojo,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Button(
                    onClick = {
                        cargando = true
                        errorMsg = null
                        SeguridadAuth.validarAcceso(
                            correo = correo,
                            clave = clave,
                            onExito = { user ->
                                cargando = false
                                onLoginExitoso(user)
                            },
                            onError = { msg ->
                                cargando = false
                                errorMsg = msg
                            }
                        )
                    },
                    enabled = !cargando,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = azul, contentColor = Color.White)
                ) {
                    Text(
                        text = if (cargando) "Verificando..." else "Ingresar al sistema",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Credencial demo: admin@thermoguard.cl / Thermo2026!",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = textoSecundario,
            textAlign = TextAlign.Center
        )
    }
}