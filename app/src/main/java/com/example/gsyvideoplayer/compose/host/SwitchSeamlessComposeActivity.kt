package com.example.gsyvideoplayer.compose.host

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.compose.native_.GSYDefaultControls
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerSurface
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController

class SwitchSeamlessComposeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SwitchSeamlessScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwitchSeamlessScreen() {
    // 16.0.0: 两处 Surface 各有自己的 View，控制器在换位时移交同一会话与输出。
    val controller = rememberGSYPlayerController()
    val snap by controller.snapshot
    val listState = rememberLazyListState()

    var currentIndex by remember { mutableIntStateOf(-1) }
    var inDetail by remember { mutableStateOf(false) }

    BackHandler(enabled = inDetail) { inDetail = false }

    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0) {
            val entry = DemoSamples.SAMPLE_LIST[currentIndex]
            // 仅在切换 item 时 setUp；点击同一 item 进入 detail 不会重新 setUp，
            // 这正是"无缝衔接"的体现。
            val builder = GSYVideoOptionBuilder()
                .setUrl(entry.url)
                .setVideoTitle(entry.title)
                .setCacheWithPlay(true)
            controller.setUp(builder, autoPlay = true)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.handoff_title)) }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.handoff_intro),
                style = MaterialTheme.typography.bodyMedium,
            )

            AnimatedVisibility(
                visible = !inDetail,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DemoSamples.SAMPLE_LIST) { entry ->
                        val idx = DemoSamples.SAMPLE_LIST.indexOf(entry)
                        val isCurrent = idx == currentIndex
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!inDetail && idx != currentIndex) currentIndex = idx
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(120.dp, 68.dp)
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    // 16.0.0: 退出动画可以重叠，两个位置必须互斥持有输出，快速返回时也重新绑定。
                                    if (isCurrent && !inDetail) {
                                        GSYPlayerSurface(
                                            controller = controller,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Text("#${idx + 1}", color = Color.White)
                                    }
                                }
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        if (isCurrent) stringResource(R.string.handoff_state, snap.state.toString(), snap.currentPosition)
                                        else stringResource(R.string.handoff_select),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (isCurrent) {
                                        Button(onClick = { inDetail = true }) { Text(stringResource(R.string.handoff_expand)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = inDetail,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(Color.Black),
                    ) {
                        if (inDetail) {
                            GSYPlayerSurface(controller, Modifier.fillMaxSize())
                            GSYDefaultControls(controller = controller, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Text(
                        stringResource(R.string.handoff_detail),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { inDetail = false }) { Text(stringResource(R.string.handoff_back)) }
                    }
                    Box(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
