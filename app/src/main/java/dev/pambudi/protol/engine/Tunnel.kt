package dev.pambudi.protol.engine

import dev.pambudi.protol.core.Node
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.Peer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

object Tunnel {
    @Volatile
    var node: Node? = null

    suspend fun peers(): List<Peer> = withContext(Dispatchers.IO) {
        val n = node ?: return@withContext emptyList()
        runCatching {
            AppStore.json.decodeFromString(ListSerializer(Peer.serializer()), n.peers())
        }.getOrDefault(emptyList())
    }

    suspend fun selfTest(): Result<String> = withContext(Dispatchers.IO) {
        val n = node ?: return@withContext Result.failure(IllegalStateException("not running"))
        runCatching { n.selfTest() }
    }
}
