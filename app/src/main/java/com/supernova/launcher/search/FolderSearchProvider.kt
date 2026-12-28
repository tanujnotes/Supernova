package com.supernova.launcher.search

// Matches launcher folders (workspace folder items and drawer folder-groups)
// by name (D3). The host supplies cheap (label, id) hits and resolves icons
// only for the few results that actually match.
class FolderSearchProvider(
    private val hits: () -> List<Hit>,
    private val icon: (Hit) -> android.graphics.drawable.Drawable?
) : SearchProvider {

    data class Hit(val itemId: String?, val groupId: String?, val label: String)

    override val id: String = ID

    override fun search(query: String): List<SearchResult> {
        val key = query.searchKey()
        val matched = hits().filter { it.label.isNotBlank() }.mapNotNull { hit ->
            val rank = when {
                hit.label.startsWith(query, ignoreCase = true) -> 0
                hit.label.contains(query, ignoreCase = true) -> 1
                else -> JapaneseSearch.match(hit.label.searchKey(), key)?.tier?.plus(2)
            }
            rank?.let { hit to it }
        }.sortedBy { it.second }.map { it.first }
        return matched.take(MAX_RESULTS).map { hit ->
            SearchResult.Folder(hit.itemId, hit.groupId, hit.label, icon(hit))
        }
    }

    companion object {
        const val ID = "folders"
        private const val MAX_RESULTS = 4
    }
}
