package com.example.ui.screens

import android.annotation.SuppressLint
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BotJavascriptInterface(private val onMessageReceived: (String) -> Unit) {
    @JavascriptInterface
    fun onWebSocketMessage(message: String) {
        // Run on main thread or handle state
        onMessageReceived(message)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DashboardScreen() {
    var isBotRunning by remember { mutableStateOf(false) }
    var selectedStrategy by remember { mutableStateOf("RSI") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var wsMessageCount by remember { mutableStateOf(0) }
    var latestPrice by remember { mutableStateOf("جاري جلب السعر...") }
    val coroutineScope = rememberCoroutineScope()
    
    val strategies = listOf("RSI", "MACD", "Moving Average")
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("لوحة تحكم البوت") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 16.dp)
                    ) {
                        Text(
                            text = "الرسائل: $wsMessageCount",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (wsMessageCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // WebView takes the remaining space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            
                            addJavascriptInterface(BotJavascriptInterface { message ->
                                coroutineScope.launch(Dispatchers.Main) {
                                    wsMessageCount++
                                    // Basic parse attempt if it's a price update (e.g., contains 'price')
                                    if (message.contains("price", ignoreCase = true) || message.length < 50) {
                                        // Update UI with partial data as demo
                                        Log.d("PocketWS", "Msg: $message")
                                    }
                                }
                            }, "AndroidBot")
                            
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    // Inject script to monkey-patch WebSocket object
                                    val jsInject = """
                                        (function() {
                                            if (window.botWsInjected) return;
                                            window.botWsInjected = true;
                                            const OriginalWebSocket = window.WebSocket;
                                            window.WebSocket = function(url, protocols) {
                                                let ws;
                                                if (protocols) {
                                                     ws = new OriginalWebSocket(url, protocols);
                                                } else {
                                                     ws = new OriginalWebSocket(url);
                                                }
                                                
                                                ws.addEventListener('message', function(event) {
                                                    if (window.AndroidBot) {
                                                        // Send data to Kotlin
                                                        window.AndroidBot.onWebSocketMessage(event.data ? event.data.toString() : "");
                                                    }
                                                });
                                                
                                                /** 
                                                 * Optional: Intercept send to see outbound data
                                                 * let originalSend = ws.send;
                                                 * ws.send = function(data) {
                                                 *     window.AndroidBot.onWebSocketMessage("OUT: " + data);
                                                 *     originalSend.apply(ws, arguments);
                                                 * };
                                                 */
                                                
                                                return ws;
                                            };
                                            window.WebSocket.prototype = OriginalWebSocket.prototype;
                                            window.WebSocket.CONNECTING = OriginalWebSocket.CONNECTING;
                                            window.WebSocket.OPEN = OriginalWebSocket.OPEN;
                                            window.WebSocket.CLOSING = OriginalWebSocket.CLOSING;
                                            window.WebSocket.CLOSED = OriginalWebSocket.CLOSED;
                                            console.log('Pocket Bot WS Injected');
                                        })();
                                    """.trimIndent()
                                    view?.evaluateJavascript(jsInject, null)
                                }
                            }
                            loadUrl("https://pocketoption.com/en/cabinet/demo-high-low/")
                        }
                    },
                    update = { view ->
                        webViewRef = view
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Bottom Control Panel
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)),
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = "الاستراتيجية الكلاسيكية:",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        strategies.forEach { strategy ->
                            FilterChip(
                                selected = selectedStrategy == strategy,
                                onClick = { selectedStrategy = strategy },
                                label = { Text(strategy) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            isBotRunning = !isBotRunning
                            val script = if (isBotRunning) {
                                "alert('تم تفعيل البوت باستخدام استراتيجية $selectedStrategy');"
                            } else {
                                "alert('تم إيقاف البوت');"
                            }
                            webViewRef?.evaluateJavascript(script, null)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isBotRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = if (isBotRunning) Icons.Default.Close else Icons.Default.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBotRunning) "إيقاف البوت" else "بدء التداول الآلي",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}
