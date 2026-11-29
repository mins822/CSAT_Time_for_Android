package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.utils.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerformanceGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(tr("성능 측정 및 최적화 가이드", "Performance & Optimization Guide"), fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = tr(
                        "1. Android Profiler를 활용한 성능 측정 방법",
                        "1. Profiling with Android Profiler"
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "• Android Studio에서 'View > Tool Windows > Profiler'를 엽니다.\n" +
                                "• 앱을 실행한 후 '+' 버튼을 눌러 현재 기기와 프로세스를 선택합니다.\n" +
                                "• 'CPU' 타임라인을 클릭하여 'Record' 버튼을 누르고 앱의 최초 로딩(데이터 로드) 과정을 녹화합니다.\n" +
                                "• 녹화를 중지한 후 Flame Chart나 Call Chart를 통해 가장 시간이 오래 걸리는 메소드(병목 지점)를 파악할 수 있습니다.\n" +
                                "• 특히 DB 접근(Room), 데이터 변환, UI Recomposition 과정에서의 지연을 중점적으로 분석하세요.",
                        "• Open 'View > Tool Windows > Profiler' in Android Studio.\n" +
                                "• Launch the app, tap '+', and select your device and process.\n" +
                                "• Open the 'CPU' timeline and press 'Record' during initial startup data loading.\n" +
                                "• Stop recording and inspect Flame/Call Charts to locate slow methods.\n" +
                                "• Focus on Room DB queries, data mapping, and UI recomposition latency."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    text = tr(
                        "2. 최초 로딩 시 알람 리스트 지연 로딩(Lazy Loading) 및 페이지네이션 제안",
                        "2. Lazy Loading & Pagination for Large Schedule Lists"
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "현재 앱은 Flow를 통해 전체 알람 목록을 한 번에 로드하고 있습니다. 수백 개의 데이터가 있을 경우 이 과정에서 프레임 드랍이 발생할 수 있습니다.\n\n" +
                                "• 페이징 라이브러리(Paging3) 도입:\n" +
                                "Room에서 'PagingSource'를 반환하도록 DAO를 수정하고, ViewModel에서 'Pager'를 사용해 데이터를 Flow<PagingData<SoundSchedule>> 형태로 변환합니다. UI에서는 'collectAsLazyPagingItems()'를 사용하여 LazyVerticalGrid에 데이터를 공급하면, 화면에 보이는 만큼만 데이터를 쿼리하고 렌더링하므로 최초 로딩 속도가 크게 개선됩니다.\n\n" +
                                "• 청크(Chunk) 단위 로딩:\n" +
                                "Paging3가 너무 무겁다면, 'LIMIT'과 'OFFSET' 쿼리를 이용해 한 번에 20~30개의 알람만 가져오고, 스크롤이 맨 아래에 도달했을 때 추가로 로드하는 간단한 무한 스크롤(Infinite Scroll) 방식을 직접 구현할 수도 있습니다.",
                        "The app currently loads the full schedule list via Flow. With hundreds of entries, this can cause frame drops on startup.\n\n" +
                                "• Paging3 Integration:\n" +
                                "Return a 'PagingSource' from the Room DAO and wrap it in a ViewModel 'Pager' exposing Flow<PagingData<SoundSchedule>>. Consuming it with 'collectAsLazyPagingItems()' queries and renders only visible items.\n\n" +
                                "• Chunked Loading:\n" +
                                "For a lighter alternative, fetch 20–30 items per page using SQL 'LIMIT' and 'OFFSET' as the user scrolls near the bottom."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("닫기", "Close"))
            }
        }
    )
}
