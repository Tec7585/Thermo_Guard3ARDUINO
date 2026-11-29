package com.thermoguard.ot

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class EstadoConexion {
    DESCONECTADO, ESCANEANDO, CONECTADO, RECONECTANDO, CONTINGENCIA
}

@SuppressLint("MissingPermission")
class BleArduinoManager(
    private val context: Context,
    private val onTemperaturaRecibida: (Double) -> Unit = {}
) {

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager.adapter
    private val handler = Handler(Looper.getMainLooper())

    private var bluetoothGatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var ultimoDispositivo: BluetoothDevice? = null

    private var intentosReconexion = 0
    private val maxIntentosReconexion = 3
    private var desconexionManual = false
    private var serviciosDescubiertos = false

    // Estados observables para Jetpack Compose
    private val _estado = MutableStateFlow(EstadoConexion.DESCONECTADO)
    val estado: StateFlow<EstadoConexion> = _estado

    private val _temperatura = MutableStateFlow("-- °C")
    val temperatura: StateFlow<String> = _temperatura

    private val _ultimoLog = MutableStateFlow("Listo para conectar con Arduino UNO R4")
    val ultimoLog: StateFlow<String> = _ultimoLog

    // Pulso periódico (keep-alive) para mantener el enlace estable y detectar cortes
    private val intervaloKeepAliveMs = 15_000L
    private val keepAliveRunnable = object : Runnable {
        override fun run() {
            if (_estado.value == EstadoConexion.CONECTADO && !desconexionManual) {
                enviarComando(IoTProtocol.CMD_PING, silencioso = true)
                handler.postDelayed(this, intervaloKeepAliveMs)
            }
        }
    }

    // 1. Escaneo optimizado para ahorro de batería (Paso 3)
    fun iniciarEscaneo() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            _ultimoLog.value = "Activa el Bluetooth del teléfono."
            return
        }

        handler.removeCallbacksAndMessages(null)
        desconexionManual = false
        intentosReconexion = 0
        serviciosDescubiertos = false
        _estado.value = EstadoConexion.ESCANEANDO
        _ultimoLog.value = "Buscando ${IoTProtocol.DEVICE_NAME}..."

        val filtro = ScanFilter.Builder()
            .setDeviceName(IoTProtocol.DEVICE_NAME)
            .build()

        val configuracion = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .build()

        scanner.startScan(listOf(filtro), configuracion, scanCallback)

        // Detiene el escaneo a los 10 segundos para ahorrar batería
        handler.postDelayed({
            if (_estado.value == EstadoConexion.ESCANEANDO) {
                scanner.stopScan(scanCallback)
                _estado.value = EstadoConexion.DESCONECTADO
                _ultimoLog.value = "No se encontró el Arduino. Escaneo detenido para ahorrar batería."
            }
        }, 10_000)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(this)
            ultimoDispositivo = result.device
            conectar(result.device)
        }
    }

    private fun conectar(device: BluetoothDevice) {
        serviciosDescubiertos = false
        _ultimoLog.value = "Conectando a ${device.name ?: "Arduino"}..."
        bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    // 2. Callback de conexión, negociación MTU (para AES-128) y reconexión automática
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    intentosReconexion = 0
                    serviciosDescubiertos = false
                    _estado.value = EstadoConexion.CONECTADO
                    _ultimoLog.value = "Conectado. Negociando canal seguro (MTU)..."
                    // Amplía el tamaño de paquete BLE para que quepan tramas cifradas AES-128
                    val solicitado = gatt.requestMtu(128)
                    if (!solicitado) {
                        gatt.discoverServices()
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    handler.removeCallbacks(keepAliveRunnable)
                    gatt.close()
                    bluetoothGatt = null
                    rxCharacteristic = null
                    serviciosDescubiertos = false
                    if (!desconexionManual) {
                        intentarReconexionAutomatica()
                    } else {
                        _estado.value = EstadoConexion.DESCONECTADO
                        _ultimoLog.value = "Desconectado de forma segura."
                    }
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (!serviciosDescubiertos) {
                _ultimoLog.value = "Canal MTU ($mtu bytes) listo. Descubriendo servicios..."
                gatt.discoverServices()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (serviciosDescubiertos) return
            serviciosDescubiertos = true

            val servicio = gatt.getService(IoTProtocol.SERVICE_UUID) ?: return
            rxCharacteristic = servicio.getCharacteristic(IoTProtocol.CHAR_RX_WRITE_UUID)
            val txChar = servicio.getCharacteristic(IoTProtocol.CHAR_TX_NOTIFY_UUID)

            if (txChar != null) {
                gatt.setCharacteristicNotification(txChar, true)
                val descriptor = txChar.getDescriptor(IoTProtocol.CCCD_UUID)
                if (descriptor != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(descriptor)
                    }
                }
                _ultimoLog.value = "Enlace seguro activo (AES-128 + Keep-Alive)."
                handler.removeCallbacks(keepAliveRunnable)
                handler.postDelayed(keepAliveRunnable, intervaloKeepAliveMs)
            }
        }

        // Compatibilidad Android 13+ (API 33+)
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            procesarMensajeEntrante(value.decodeToString())
        }

        // Compatibilidad Android 8 a 12 (API < 33)
        @Deprecated("Deprecated in API 33")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                procesarMensajeEntrante(bytes.decodeToString())
            }
        }
    }

    // 3. Descifrado AES-128, verificación de integridad y envío a almacenamiento/Firebase
    private fun procesarMensajeEntrante(trama: String) {
        val mensajeValido = IoTProtocol.validarYExtraer(trama)
        if (mensajeValido == null) {
            _ultimoLog.value = "Dato descartado: error de cifrado o integridad."
            return
        }
        when {
            mensajeValido.startsWith("TEMP:") -> {
                val valor = mensajeValido.removePrefix("TEMP:").trim()
                _temperatura.value = "$valor °C"
                _ultimoLog.value = "Lectura íntegra y verificada: $valor °C"
                valor.toDoubleOrNull()?.let { onTemperaturaRecibida(it) }
            }
            mensajeValido == "PONG" || mensajeValido == "SYS:PONG" -> {
                // Respuesta del keep-alive: confirma que el enlace sigue vivo sin ensuciar el log
            }
            else -> {
                _ultimoLog.value = "Respuesta Arduino: $mensajeValido"
            }
        }
    }

    // 4. Envío cifrado de comandos a sensores y actuadores (Pasos 3, 4 y 6)
    fun enviarComando(comando: String, silencioso: Boolean = false) {
        val gatt = bluetoothGatt
        val charRx = rxCharacteristic
        if (gatt == null || charRx == null || _estado.value != EstadoConexion.CONECTADO) {
            if (!silencioso) _ultimoLog.value = "Sin conexión: no se pudo enviar $comando"
            return
        }

        val payload = IoTProtocol.empaquetarComando(comando).toByteArray(Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(charRx, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            charRx.value = payload
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(charRx)
        }
        if (!silencioso) {
            val sello = if (IoTProtocol.USAR_CIFRADO) " [AES-128]" else ""
            _ultimoLog.value = "Enviado$sello: $comando"
        }
    }

    // 5. Reconexión Automática y Plan de Contingencia
    private fun intentarReconexionAutomatica() {
        val dispositivo = ultimoDispositivo ?: return
        if (intentosReconexion < maxIntentosReconexion) {
            intentosReconexion++
            _estado.value = EstadoConexion.RECONECTANDO
            val esperaMs = intentosReconexion * 3000L
            _ultimoLog.value = "Conexión perdida. Reintentando ($intentosReconexion/$maxIntentosReconexion)..."
            handler.postDelayed({
                if (!desconexionManual) conectar(dispositivo)
            }, esperaMs)
        } else {
            _estado.value = EstadoConexion.CONTINGENCIA
            _ultimoLog.value = "CONTINGENCIA: Falló reconexión. Revisar placa física o activar respaldo manual."
        }
    }

    // 6. Desconexión segura garantizada (detiene escaneo, keep-alive, reintentos y libera GATT)
    fun desconectar() {
        desconexionManual = true
        serviciosDescubiertos = false
        handler.removeCallbacksAndMessages(null)
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {}
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        rxCharacteristic = null
        _estado.value = EstadoConexion.DESCONECTADO
        _ultimoLog.value = "Desconectado de forma segura."
    }
}