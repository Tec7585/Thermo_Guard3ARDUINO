package com.thermoguard.ot

import android.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object IoTProtocol {
    // Nombre exacto con el que Maxi configurará el Arduino UNO R4 WiFi
    const val DEVICE_NAME = "ThermoGuard_R4"

    // UUIDs estándar tipo Serial por BLE (Nordic UART Service)
    val SERVICE_UUID: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    val CHAR_RX_WRITE_UUID: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E") // App -> Arduino
    val CHAR_TX_NOTIFY_UUID: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E") // Arduino -> App
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Comandos que TU APP envía al Arduino (Pasos 3, 4 y estabilidad)
    const val CMD_LEER_SENSOR = "SENS:READ"
    const val CMD_RELE_ON = "ACT:RELE:ON"
    const val CMD_RELE_OFF = "ACT:RELE:OFF"
    const val CMD_BUZZER_ON = "ACT:BUZ:ON"
    const val CMD_BUZZER_OFF = "ACT:BUZ:OFF"
    const val CMD_MODO_AHORRO = "PWR:LOW"
    const val CMD_PING = "SYS:PING"

    // Seguridad ISO/IEC 27000 (Paso 6): Confidencialidad con AES-128
    // Clave compartida de 16 bytes exactos (128 bits) que también usará el Arduino
    private const val CLAVE_AES_128 = "TG2026_ISO27000!"
    const val USAR_CIFRADO = true

    private fun cifrarAES(textoPlano: String): String {
        val keySpec = SecretKeySpec(CLAVE_AES_128.toByteArray(Charsets.UTF_8), "AES")
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val cifrado = cipher.doFinal(textoPlano.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cifrado, Base64.NO_WRAP)
    }

    private fun descifrarAES(textoBase64: String): String? {
        return try {
            val keySpec = SecretKeySpec(CLAVE_AES_128.toByteArray(Charsets.UTF_8), "AES")
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val bytesDecodificados = Base64.decode(textoBase64, Base64.NO_WRAP)
            String(cipher.doFinal(bytesDecodificados), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    // Integridad ISO/IEC 27000: Checksum XOR para detectar alteraciones o corrupción
    fun calcularChecksum(mensaje: String): String {
        var xor = 0
        for (c in mensaje) {
            xor = xor xor c.code
        }
        return "%02X".format(xor)
    }

    // Empaqueta un comando con integridad + cifrado AES-128
    fun empaquetarComando(comando: String): String {
        val conIntegridad = "$comando*${calcularChecksum(comando)}"
        return if (USAR_CIFRADO) {
            "ENC:${cifrarAES(conIntegridad)}\n"
        } else {
            "$conIntegridad\n"
        }
    }

    // Descifra (si viene con ENC:) y verifica la integridad del mensaje del Arduino
    fun validarYExtraer(tramaCruda: String): String? {
        val limpia = tramaCruda.trim()
        val textoPlano = if (limpia.startsWith("ENC:")) {
            descifrarAES(limpia.removePrefix("ENC:")) ?: return null
        } else {
            limpia
        }

        if (!textoPlano.contains("*")) return textoPlano
        val partes = textoPlano.split("*")
        if (partes.size != 2) return null
        val contenido = partes[0]
        val checksumRecibido = partes[1].uppercase()
        return if (calcularChecksum(contenido) == checksumRecibido) contenido else null
    }
}