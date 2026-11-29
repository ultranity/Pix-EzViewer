package com.perol.asdpl.pixivez.feature.search

import android.app.Activity
import android.content.Intent
import android.view.View
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.appSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object SearchRouter {
    internal const val KEYWORD = "keyword"
    internal const val INITIAL_TAB = "initial_tab"
    internal const val NOVEL = "novel"
    internal const val SEARCH_BAR = "search_bar"

    fun startWordSearch(
        caller: Activity,
        word: String,
        initialTab: Int = 0,
        historyWord: String = word,
        novel: Boolean = appSettings.novelMode,
        source: View? = null,
    ) {
        recordWord(historyWord)
        caller.startActivity(
            Intent(caller, SearchResultActivity::class.java)
                .putExtra(KEYWORD, word)
                .putExtra(INITIAL_TAB, initialTab)
                .putExtra(NOVEL, novel),
            source?.let { caller.sharedElementOptions(it, SEARCH_BAR) },
        )
    }

    internal fun recordWord(word: String) {
        val app = PxEZApp.instance
        app.applicationScope.launch(Dispatchers.Main.immediate) {
            HistoryDatabase.getInstance(app).searchHistoryDao().insert(word)
        }
    }
}
