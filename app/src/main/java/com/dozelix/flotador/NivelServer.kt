package com.dozelix.flotador

import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket

class NivelServer(
    private val port: Int = 44820,
    private val onNivel: (String) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun start() {
        scope.launch {
            try {
                serverSocket = ServerSocket(port)
                while (isActive) {
                    val client = serverSocket!!.accept()
                    launch {
                        try {
                            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                try {
                                    val json = JSONObject(line!!)
                                    val nivel = json.optString("nivel", "DESCONOCIDO")
                                    onNivel(nivel)
                                } catch (_: Exception) { }
                            }
                        } finally {
                            client.close()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun stop() {
        scope.cancel()
        try { serverSocket?.close() } catch (_: Exception) { }
    }
}
