package com.metrolist.shared.listentogether.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.metrolist.shared.listentogether.ListenTogetherManager
import com.metrolist.shared.listentogether.network.ChatContentTypes
import com.metrolist.shared.listentogether.network.ChatMessagePayload
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val TENOR_KEY = "YOUR_TENOR_API_KEY" // free key: developers.google.com/tenor

@Serializable
private data class TenorResponse(val results: List<TenorResult> = emptyList())

@Serializable
private data class TenorResult(
    val content_description: String = "",
    val media_formats: Map<String, TenorMedia> = emptyMap(),
)

@Serializable
private data class TenorMedia(val url: String = "")

@Composable
fun ListenTogetherChatSheet(
    manager: ListenTogetherManager,
    selfId: String,
    selfName: String,
) {
    val messages by manager.chatMessages.collectAsState()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var panel by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) { manager.requestChatHistory() }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(messages, key = { it.messageId }) { msg ->
                ChatBubble(msg, isMine = msg.senderId == selfId || msg.senderUsername == selfName)
            }
        }

        if (panel == 1) {
            GifPanel { url ->
                manager.sendChatMessage(ChatContentTypes.GIF, url)
                panel = 0
            }
        }
        if (panel == 2) {
            StickerPanel { id ->
                manager.sendChatMessage(ChatContentTypes.STICKER, id)
                panel = 0
            }
        }

        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
            IconButton(onClick = { panel = if (panel == 1) 0 else 1 }) { Icon(Icons.Default.Gif, "GIFs") }
            IconButton(onClick = { panel = if (panel == 2) 0 else 2 }) { Icon(Icons.Default.StickyNote2, "Stickers") }
            TextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message") },
                maxLines = 4,
            )
            Spacer(Modifier.width(6.dp))
            FilledIconButton(
                onClick = {
                    manager.sendChatMessage(ChatContentTypes.TEXT, input.trim())
                    input = ""
                },
                enabled = input.isNotBlank(),
            ) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
        }
    }
}

@Composable
private fun ChatBubble(msg: ChatMessagePayload, isMine: Boolean) {
    val alignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleColor = if (isMine) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceVariant

    Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
        Surface(color = bubbleColor, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 260.dp)) {
                if (!isMine) {
                    Text(msg.senderUsername, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
                when (msg.type) {
                    ChatContentTypes.GIF -> AsyncImage(
                        model = msg.payload,
                        contentDescription = "GIF",
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    ChatContentTypes.STICKER -> Text(
                        text = stickerEmoji(msg.payload),
                        style = MaterialTheme.typography.displaySmall,
                    )
                    else -> Text(msg.payload)
                }
            }
        }
    }
}

private fun stickerEmoji(key: String): String = when (key.substringAfterLast("/")) {
    "heart" -> "❤️"
    "fire" -> "🔥"
    "thumbsup" -> "👍"
    "crylaugh" -> "😂"
    "clap" -> "👏"
    "musical" -> "🎵"
    "party" -> "🎉"
    "sad" -> "😢"
    else -> "⭐"
}

@Composable
private fun StickerPanel(onPick: (String) -> Unit) {
    val stickers = listOf("default/heart", "default/fire", "default/thumbsup", "default/crylaugh",
        "default/clap", "default/musical", "default/party", "default/sad")
    Surface(Modifier.fillMaxWidth().height(200.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Stickers", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                stickers.take(4).forEach { s ->
                    Text(stickerEmoji(s), style = MaterialTheme.typography.displayMedium,
                        modifier = Modifier.clickable { onPick(s) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                stickers.drop(4).forEach { s ->
                    Text(stickerEmoji(s), style = MaterialTheme.typography.displayMedium,
                        modifier = Modifier.clickable { onPick(s) })
                }
            }
        }
    }
}

@Composable
private fun GifPanel(onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var gifs by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val client = remember { HttpClient() }
    val json = remember { Json { ignoreUnknownKeys = true } }

    fun search(q: String) {
        if (q.length < 3 || TENOR_KEY == "YOUR_TENOR_API_KEY") return
        scope.launch {
            runCatching {
                val raw: String = client.get("https://tenor.googleapis.com/v2/search") {
                    parameter("q", q)
                    parameter("key", TENOR_KEY)
                    parameter("limit", 20)
                    parameter("media_filter", "tinygif")
                }.body()
                gifs = json.decodeFromString<TenorResponse>(raw)
                    .results.mapNotNull { it.media_formats["tinygif"]?.url }
            }
        }
    }

    Column(Modifier.fillMaxWidth().height(260.dp).padding(8.dp)) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search GIFs...") }, singleLine = true,
        )
        LaunchedEffect(query) { search(query) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 8.dp)) {
            items(gifs.chunked(3)) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { url ->
                        AsyncImage(
                            model = url, contentDescription = "GIF",
                            modifier = Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                                .clickable { onPick(url) },
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }
        }
    }
}
