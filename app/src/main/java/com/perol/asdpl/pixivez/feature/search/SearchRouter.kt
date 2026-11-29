package com.perol.asdpl.pixivez.feature.search

import android.app.Activity
import android.content.Intent
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.novel.NovelSearchResultActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// 搜索词统一分派入口:所有"按词搜索"一律走这里,按 main_mode 落地
// 小说/插画结果页。各调用点不得自建 Intent,否则小说模式路由会漏
object SearchRouter {
    // 插画结果页经 setResult 回传编辑后的词,SearchActivity 以此回填搜索框
    const val REQUEST_WORD = 775

    fun startWordSearch(
        caller: Activity,
        word: String,
        initialTab: Int = 0,
        historyWord: String = word,
    ) {
        val app = PxEZApp.instance
        app.applicationScope.launch(Dispatchers.Main.immediate) {
            HistoryDatabase.getInstance(app).searchHistoryDao().insert(historyWord)
        }
        if (appSettings.novelMode) {
            NovelSearchResultActivity.start(caller, word)
        } else {
            caller.startActivityForResult(
                Intent(caller, SearchResultActivity::class.java)
                    .setAction("search.result")
                    .putExtra("keyword", word)
                    .putExtra("type", initialTab),
                REQUEST_WORD,
            )
        }
    }
}
