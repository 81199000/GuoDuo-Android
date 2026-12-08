package me.rrmm.guoduo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ink.pengfei.lvguo.model.Series
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rrmm.guoduo.data.Api
import me.rrmm.guoduo.data.readable
import me.rrmm.guoduo.data.ref

object SearchModel {
    var text by mutableStateOf("")
    /** 已经搜出结果的那个词；空 = 还没搜 */
    var query by mutableStateOf("")
    val results = mutableStateListOf<Series>()
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var page by mutableIntStateOf(0)
    private var more = false

    suspend fun search(word: String) {
        val q = word.trim()
        if (q.isEmpty()) return
        text = q; query = q; results.clear(); page = 0; more = true; suggestions = emptyList()
        next()
    }

    suspend fun next() {
        if (loading || !more || query.isEmpty()) return
        loading = true; error = null
        try {
            val result = Api.search(query, page + 1)
            page = result.number.coerceAtLeast(page + 1)
            val known = results.mapTo(HashSet()) { it.seriesId }
            val fresh = result.items.filter { known.add(it.seriesId) }
            results.addAll(fresh)
            more = result.more && fresh.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.readable()
        } finally {
            loading = false
        }
    }
}

@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    val posture = LocalPosture.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val submit: (String) -> Unit = { word -> keyboard?.hide(); focus.clearFocus(); scope.launch { SearchModel.search(word) } }
    val model = SearchModel

    // 联想词：停手 300 毫秒再查
    LaunchedEffect(model.text) {
        val typed = model.text.trim()
        if (typed.isEmpty() || typed == model.query) { model.suggestions = emptyList(); return@LaunchedEffect }
        delay(300)
        model.suggestions = try { Api.suggest(typed) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        TextField(
            value = model.text,
            onValueChange = { model.text = it },
            placeholder = { Text("搜剧名", color = GD.text3) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = GD.text2) },
            trailingIcon = {
                if (model.text.isNotEmpty()) IconButton(onClick = { model.text = ""; model.query = ""; model.results.clear(); model.error = null }) {
                    Icon(Icons.Filled.Close, contentDescription = "清空", tint = GD.text2)
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(model.text) }),
            shape = RoundedCornerShape(GD.radius),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = GD.surface, unfocusedContainerColor = GD.surface,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = GD.text, unfocusedTextColor = GD.text, cursorColor = GD.accent,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        when {
            model.suggestions.isNotEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                items(model.suggestions) { word ->
                    Text(
                        word, color = GD.text, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable { submit(word) }.padding(horizontal = 20.dp, vertical = 13.dp),
                    )
                }
            }
            model.results.isNotEmpty() -> LazyVerticalGrid(
                columns = GridCells.Adaptive(if (posture.roomy) 132.dp else 104.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(model.results, key = { _, s -> s.seriesId }) { i, s ->
                    if (i >= model.results.size - 4) LaunchedEffect(model.results.size) { model.next() }
                    SeriesCard(s.ref(), null, sub = s.epText()) { nav.open(s.ref()) }
                }
                if (model.loading) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(64.dp)) { Loading() } }
                model.error?.let { message ->
                    item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(96.dp)) { ErrorBox(message) { scope.launch { model.next() } } } }
                }
            }
            model.loading -> Loading()
            model.error != null -> ErrorBox(model.error ?: "") { scope.launch { model.search(model.query) } }
            model.query.isNotEmpty() -> ErrorBox("没有搜到「${model.query}」")
            else -> ErrorBox("输入剧名，按键盘上的搜索")
        }
    }
}
