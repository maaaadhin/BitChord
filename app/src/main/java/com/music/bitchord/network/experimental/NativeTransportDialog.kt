package com.music.bitchord.network.experimental

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

@Composable
fun NativeTransportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    val supported = Build.SUPPORTED_ABIS.contains("arm64-v8a")

    var imported by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("") }
    var sessionActive by remember { mutableStateOf(NativeConfigController.hasSession()) }

    LaunchedEffect(Unit) {
        try {
            imported = withContext(Dispatchers.IO) {
                SecureConfigStorage.exists(context)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = "Unable to access configuration."
        } finally {
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !busy && !sessionActive) {
            busy = true

            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val buffer = ByteArray(65537)

                        try {
                            val count = context.contentResolver
                                .openInputStream(uri)?.use { input ->
                                    var total = 0

                                    while (total < buffer.size) {
                                        val n = input.read(
                                            buffer,
                                            total,
                                            buffer.size - total
                                        )
                                        if (n <= 0) break
                                        total += n
                                    }

                                    total
                                } ?: error("Cannot open file")

                            require(count in 1..65536)

                            val config = buffer.copyOf(count)

                            try {
                                SecureConfigStorage.save(
                                    context, config
                                )
                            } finally {
                                config.fill(0)
                            }
                        } finally {
                            buffer.fill(0)
                        }
                    }

                    imported = true
                    message = "Configuration imported."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message = "Configuration import failed."
                } finally {
                    busy = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!busy) onDismiss()
        },
        title = { Text("Native transport") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Experimental HTTPS connectivity diagnostics")

                Text(
                    if (imported) "Configuration: Imported"
                    else "Configuration: Not imported"
                )

                Text("Storage: Android Keystore encryption")

                Text(
                    if (sessionActive) "Session: Active"
                    else "Session: Inactive"
                )

                if (!supported) {
                    Text("Native engine requires ARM64.")
                }

                OutlinedButton(
                    enabled = !busy && supported && !sessionActive,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        picker.launch(arrayOf("*/*"))
                    }
                ) {
                    Text("Import configuration")
                }

                OutlinedButton(
                    enabled = !busy && supported &&
                        (imported || sessionActive),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        val stopping = sessionActive

                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    if (stopping) {
                                        NativeConfigController.stopSession()
                                    } else {
                                        NativeConfigController.startSession(context)
                                    }
                                }

                                message = when {
                                    result != 0 -> "Session operation failed: $result"
                                    stopping -> "Session stopped."
                                    else -> "Session started. Test connectivity to verify."
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = "Session operation failed."
                            } finally {
                                sessionActive = NativeConfigController.hasSession()
                                busy = false
                            }
                        }
                    }
                ) {
                    Text(
                        if (sessionActive) "Stop session"
                        else "Start session"
                    )
                }

                Button(
                    enabled = imported && !busy && supported,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        message = "Testing connection..."

                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    if (sessionActive) {
                                NativeConfigController.testSession()
                            } else {
                                NativeConfigController.runDiagnostic(context)
                            }
                                }

                                message = if (result == 200) {
                                    "HTTPS connection successful."
                                } else {
                                    "Connection failed: $result"
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = "Connection test failed."
                            } finally {
                                sessionActive = NativeConfigController.hasSession()
                                busy = false
                            }
                        }
                    }
                ) {
                    Text("Test connection")
                }

                TextButton(
                    enabled = imported && !busy && !sessionActive,
                    onClick = {
                        busy = true

                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    SecureConfigStorage.delete(context)
                                }

                                imported = false
                                message = "Configuration deleted."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = "Deletion failed."
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) {
                    Text(
                        "Delete configuration",
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (busy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (message.isNotBlank()) {
                    Text(message)
                }

                Text(
                    "Diagnostics do not change normal app networking.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = onDismiss
            ) {
                Text("Close")
            }
        }
    )
}
