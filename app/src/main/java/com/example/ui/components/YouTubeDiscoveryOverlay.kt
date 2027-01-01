package com.example.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.discovery.DetectedSmartLink
import com.example.discovery.DiscoverySmartLink
import com.example.discovery.SharedQueueItem
import com.example.discovery.YouTubeDiscoveryService
import com.example.discovery.YouTubeVideoItem
import com.example.ui.theme.CinemaCoral
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CinemaIndigo = Color(0xFF6366F1)
private val PanelBg = Color(0xFF0B0F1A)
private val HandleBg = Color(0xCC131926)
private val HandleBorder = Color(0x806366F1)
private val RowDivider = Color(0x1FFFFFFF)
private val MutedText = Color(0xFF94A3B8)
private val SubtleCard = Color(0xFF141B2B)

private const val OVERLAY_HANDLE_PREFS_NAME = "cinesync_prefs"
private const val OVERLAY_KEY_OFFSET_Y = "search_handle_offset_y_px"
private const val OVERLAY_KEY_DOCKED_RIGHT = "search_handle_docked_right"

/**
 * Minimal, unobtrusive, draggable floating search pill defaulting to the LEFT edge.
 * Persists Y offset and docked edge in SharedPreferences (`cinesync_prefs`).
 */
@Composable
fun FloatingSearchHandle(
  visible: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!visible) return
  val context = LocalContext.current
  val density = LocalDensity.current
  val prefs = remember(context) {
    context.applicationContext.getSharedPreferences(OVERLAY_HANDLE_PREFS_NAME, Context.MODE_PRIVATE)
  }
  var dragOffsetY by remember { mutableFloatStateOf(prefs.getFloat(OVERLAY_KEY_OFFSET_Y, 0f)) }
  var dragOffsetX by remember { mutableFloatStateOf(0f) }
  var dockedRight by remember { mutableStateOf(prefs.getBoolean(OVERLAY_KEY_DOCKED_RIGHT, false)) }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val maxOffsetYPx = with(density) { (maxHeight - 160.dp).coerceAtLeast(80.dp).toPx() / 2f }
    val widthPx = with(density) { maxWidth.toPx() }
    val pillShape = if (dockedRight) {
      RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    } else {
      RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp)
    }

    Surface(
      shape = pillShape,
      color = HandleBg,
      border = BorderStroke(0.8.dp, HandleBorder),
      modifier = Modifier
        .align(if (dockedRight) Alignment.CenterEnd else Alignment.CenterStart)
        .padding(start = if (dockedRight) 0.dp else 2.dp, end = if (dockedRight) 2.dp else 0.dp)
        .graphicsLayer {
          translationX = dragOffsetX
          translationY = dragOffsetY.coerceIn(-maxOffsetYPx, maxOffsetYPx)
          alpha = 0.72f
        }
        .pointerInput(maxOffsetYPx, widthPx, dockedRight) {
          detectDragGestures(
            onDragEnd = {
              val crossedCenter = if (dockedRight) {
                dragOffsetX < -(widthPx * 0.35f)
              } else {
                dragOffsetX > (widthPx * 0.35f)
              }
              val nextDockedRight = if (crossedCenter) !dockedRight else dockedRight
              val clampedY = dragOffsetY.coerceIn(-maxOffsetYPx, maxOffsetYPx)
              dragOffsetY = clampedY
              dragOffsetX = 0f
              dockedRight = nextDockedRight
              prefs.edit()
                .putFloat(OVERLAY_KEY_OFFSET_Y, clampedY)
                .putBoolean(OVERLAY_KEY_DOCKED_RIGHT, nextDockedRight)
                .apply()
            },
            onDragCancel = {
              dragOffsetX = 0f
            },
          ) { change, dragAmount ->
            change.consume()
            dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(-maxOffsetYPx, maxOffsetYPx)
            val maxX = (widthPx - 64f).coerceAtLeast(100f)
            dragOffsetX = if (dockedRight) {
              (dragOffsetX + dragAmount.x).coerceIn(-maxX, 0f)
            } else {
              (dragOffsetX + dragAmount.x).coerceIn(0f, maxX)
            }
          }
        }
        .clickable(onClick = onClick),
    ) {
      Box(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Search,
          contentDescription = "Search YouTube",
          tint = Color.White,
          modifier = Modifier.size(19.dp),
        )
      }
    }
  }
}

/**
 * Compact YouTube-style discovery & shared "Up Next" queue panel.
 * Portrait: covers ONLY the bottom area below the movie screen.
 * Fullscreen: right-side drawer (320.dp) with translucent dark fill (zero Modifier.blur()).
 */
@Composable
fun CompactDiscoveryPanel(
  visible: Boolean,
  isFullscreen: Boolean,
  currentVideoId: String,
  currentVideoTitle: String,
  queue: List<SharedQueueItem>,
  onPlayVideo: (YouTubeVideoItem) -> Unit,
  onPlayDirectLink: (url: String, title: String) -> Unit,
  onAddToQueue: (YouTubeVideoItem) -> Unit,
  onPlayQueueItem: (SharedQueueItem) -> Unit,
  onRemoveQueueItem: (String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (visible) {
    BackHandler(onBack = onDismiss)
  }

  val enterAnim = if (isFullscreen) {
    slideInHorizontally { it } + fadeIn()
  } else {
    slideInVertically { it } + fadeIn()
  }
  val exitAnim = if (isFullscreen) {
    slideOutHorizontally { it } + fadeOut()
  } else {
    slideOutVertically { it } + fadeOut()
  }

  AnimatedVisibility(
    visible = visible,
    enter = enterAnim,
    exit = exitAnim,
    modifier = modifier,
  ) {
    Surface(
      color = PanelBg,
      shape = if (isFullscreen) {
        RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
      } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
      },
      border = BorderStroke(0.8.dp, Color(0x336366F1)),
      modifier = if (isFullscreen) {
        Modifier
          .width(320.dp)
          .fillMaxHeight()
      } else {
        Modifier.fillMaxSize()
      },
    ) {
      DiscoveryPanelContent(
        currentVideoId = currentVideoId,
        currentVideoTitle = currentVideoTitle,
        queue = queue,
        onPlayVideo = {
          onPlayVideo(it)
          onDismiss()
        },
        onPlayDirectLink = { url, title ->
          onPlayDirectLink(url, title)
          onDismiss()
        },
        onAddToQueue = onAddToQueue,
        onPlayQueueItem = {
          onPlayQueueItem(it)
          onDismiss()
        },
        onRemoveQueueItem = onRemoveQueueItem,
        onDismiss = onDismiss,
      )
    }
  }
}

@Composable
private fun DiscoveryPanelContent(
  currentVideoId: String,
  currentVideoTitle: String,
  queue: List<SharedQueueItem>,
  onPlayVideo: (YouTubeVideoItem) -> Unit,
  onPlayDirectLink: (url: String, title: String) -> Unit,
  onAddToQueue: (YouTubeVideoItem) -> Unit,
  onPlayQueueItem: (SharedQueueItem) -> Unit,
  onRemoveQueueItem: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val scope = rememberCoroutineScope()
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val searchFocusRequester = remember { FocusRequester() }

  // Strictly local search input state (isolated from playback UiState -> zero cursor jump)
  var queryField by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(""))
  }
  var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = For You, 1 = Up Next
  var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
  var activeSearchQuery by rememberSaveable { mutableStateOf("") }

  var autocompleteSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
  var showSuggestions by remember { mutableStateOf(false) }

  BackHandler(enabled = isSearchExpanded) {
    showSuggestions = false
    focusManager.clearFocus()
    keyboardController?.hide()
    isSearchExpanded = false
  }

  LaunchedEffect(isSearchExpanded) {
    if (isSearchExpanded) {
      delay(60L)
      runCatching { searchFocusRequester.requestFocus() }
      keyboardController?.show()
    }
  }

  var videoItems by remember { mutableStateOf<List<YouTubeVideoItem>>(emptyList()) }
  var isLoading by remember { mutableStateOf(false) }
  var isLoadingMore by remember { mutableStateOf(false) }
  var hasMorePages by remember { mutableStateOf(true) }
  var loadMoreFailed by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }

  var forYouPageIndex by remember { mutableIntStateOf(0) }
  val seenForYouIds = remember(currentVideoId) { LinkedHashSet<String>() }
  val seenForYouTitles = remember(currentVideoId) { LinkedHashSet<String>() }
  val listState = rememberLazyListState()
  val refreshRotation = remember { Animatable(0f) }

  var searchJob by remember { mutableStateOf<Job?>(null) }
  var autocompleteJob by remember { mutableStateOf<Job?>(null) }

  val maxForYouItems = 60

  val categoryCache = remember { androidx.compose.runtime.mutableStateMapOf<String, List<YouTubeVideoItem>>() }
  var selectedCategory by rememberSaveable { mutableStateOf("All") }
  var activeRequestToken by remember { mutableIntStateOf(0) }

  fun runSearch(rawQuery: String, cacheCategoryKey: String? = null) {
    val q = rawQuery.trim()
    if (q.isEmpty()) {
      activeSearchQuery = ""
      showSuggestions = false
      autocompleteSuggestions = emptyList()
      return
    }
    searchJob?.cancel()
    autocompleteJob?.cancel()
    showSuggestions = false
    activeTab = 0
    activeSearchQuery = q

    if (cacheCategoryKey != null) {
      val cached = categoryCache[cacheCategoryKey] ?: YouTubeDiscoveryService.getCachedCategory(cacheCategoryKey)
      if (!cached.isNullOrEmpty()) {
        categoryCache[cacheCategoryKey] = cached
        videoItems = cached
        isLoading = false
        isLoadingMore = false
        loadMoreFailed = false
        errorText = null
        return
      }
    }

    isLoading = true
    isLoadingMore = false
    loadMoreFailed = false
    errorText = null
    val token = activeRequestToken + 1
    activeRequestToken = token
    searchJob = scope.launch {
      val result = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
        if (cacheCategoryKey != null) {
          YouTubeDiscoveryService.fetchCategory(cacheCategoryKey)
        } else {
          YouTubeDiscoveryService.searchVideos(q)
        }
      }
      if (token != activeRequestToken) return@launch
      isLoading = false
      if (result == null) {
        videoItems = emptyList()
        errorText = "Took too long. Tap to retry."
      } else {
        result.onSuccess { list ->
          videoItems = list
          if (cacheCategoryKey != null && list.isNotEmpty()) {
            categoryCache[cacheCategoryKey] = list
          }
          if (list.isEmpty()) errorText = "No videos found. Tap to retry."
        }.onFailure {
          videoItems = emptyList()
          errorText = "Network error. Tap to retry."
        }
      }
    }
  }

  fun loadForYouBatch(resetList: Boolean, advancePage: Boolean) {
    if (activeSearchQuery.isNotBlank()) return
    if (!resetList && (isLoading || isLoadingMore || !hasMorePages || videoItems.size >= maxForYouItems)) return
    searchJob?.cancel()
    if (resetList) {
      isLoading = true
      isLoadingMore = false
      hasMorePages = true
      loadMoreFailed = false
      errorText = null
    } else {
      isLoadingMore = true
      loadMoreFailed = false
    }
    val targetPage = if (advancePage) forYouPageIndex + 1 else forYouPageIndex
    forYouPageIndex = targetPage
    val token = activeRequestToken + 1
    activeRequestToken = token
    val capturedVideoId = currentVideoId
    val capturedTitle = currentVideoTitle
    searchJob = scope.launch {
      try {
        if (resetList) {
          launch {
            refreshRotation.snapTo(0f)
            refreshRotation.animateTo(
              targetValue = 360f,
              animationSpec = tween(durationMillis = 520, easing = LinearEasing),
            )
          }
        }
        val timedResult = kotlinx.coroutines.withTimeoutOrNull(6_000L) {
          YouTubeDiscoveryService.fetchVariedForYouBatch(
            videoId = capturedVideoId,
            currentTitle = capturedTitle,
            pageIndex = targetPage,
            maxItems = 20,
          )
        }
        if (token != activeRequestToken) return@launch

        if (timedResult == null) {
          if (resetList) {
            videoItems = emptyList()
            hasMorePages = false
            errorText = "Took too long. Tap to retry."
          } else {
            hasMorePages = false
            loadMoreFailed = true
          }
          return@launch
        }

        timedResult.onSuccess { rawList ->
          val filtered = com.example.discovery.SongTitleDeduplicator.filterCandidates(
            candidates = rawList,
            currentVideoId = capturedVideoId,
            currentTitle = capturedTitle,
            seenVideoIds = seenForYouIds,
            seenNormalizedTitles = seenForYouTitles,
          )
          if (resetList) {
            videoItems = filtered.take(maxForYouItems)
            if (videoItems.isEmpty()) {
              // One bounded fallback page when strict filter empties the first batch
              val fallback = kotlinx.coroutines.withTimeoutOrNull(4_000L) {
                YouTubeDiscoveryService.fetchVariedForYouBatch(
                  videoId = capturedVideoId,
                  currentTitle = capturedTitle,
                  pageIndex = targetPage + 1,
                  maxItems = 20,
                )
              }?.getOrDefault(emptyList()).orEmpty()
              if (token != activeRequestToken) return@launch
              val fallbackFiltered = com.example.discovery.SongTitleDeduplicator.filterCandidates(
                candidates = fallback,
                currentVideoId = capturedVideoId,
                currentTitle = capturedTitle,
                seenVideoIds = seenForYouIds,
                seenNormalizedTitles = seenForYouTitles,
              )
              forYouPageIndex = targetPage + 1
              videoItems = fallbackFiltered.take(maxForYouItems)
            }
            if (videoItems.isNotEmpty()) {
              categoryCache["All"] = videoItems
              hasMorePages = true
              errorText = null
            } else {
              hasMorePages = false
              errorText = "No fresh suggestions right now. Tap ↻."
            }
          } else {
            val existingIds = videoItems.mapTo(HashSet()) { it.videoId }
            val uniqueNew = filtered.filter { existingIds.add(it.videoId) }
            if (uniqueNew.isNotEmpty()) {
              videoItems = (videoItems + uniqueNew).take(maxForYouItems)
              if (videoItems.size >= maxForYouItems) hasMorePages = false
            } else {
              hasMorePages = false
              loadMoreFailed = true
            }
          }
        }.onFailure {
          if (resetList) {
            hasMorePages = false
            errorText = "Could not load suggestions. Tap Retry."
          } else {
            hasMorePages = false
            loadMoreFailed = true
          }
        }
      } finally {
        if (token == activeRequestToken) {
          isLoading = false
          isLoadingMore = false
        }
      }
    }
  }

  // Cancel any in-flight work when panel closes
  DisposableEffect(Unit) {
    onDispose {
      searchJob?.cancel()
      autocompleteJob?.cancel()
    }
  }

  // Load related videos when opened or when current videoId changes (and search is empty)
  LaunchedEffect(currentVideoId, activeSearchQuery) {
    if (activeSearchQuery.isBlank()) {
      forYouPageIndex = 0
      loadForYouBatch(resetList = true, advancePage = false)
    }
  }

  // Auto-load next filtered batch when scrolling near the bottom of For You
  LaunchedEffect(listState, activeTab, activeSearchQuery, hasMorePages, isLoading, isLoadingMore, loadMoreFailed) {
    snapshotFlow {
      val info = listState.layoutInfo
      val total = info.totalItemsCount
      val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
      total > 0 && lastVisible >= total - 3
    }.collect { nearBottom ->
      if (nearBottom && activeTab == 0 && activeSearchQuery.isBlank() &&
        hasMorePages && !isLoading && !isLoadingMore && !loadMoreFailed && videoItems.size < maxForYouItems
      ) {
        loadForYouBatch(resetList = false, advancePage = true)
      }
    }
  }

  // Debounced (300ms) YouTube autocomplete while typing
  LaunchedEffect(queryField.text) {
    autocompleteJob?.cancel()
    val trimmed = queryField.text.trim()
    val isSmartLink = DiscoverySmartLink.detect(trimmed) != null
    if (trimmed.length < 2 || isSmartLink || trimmed == activeSearchQuery) {
      autocompleteSuggestions = emptyList()
      showSuggestions = false
      return@LaunchedEffect
    }
    autocompleteJob = scope.launch {
      delay(300L)
      val list = YouTubeDiscoveryService.fetchAutocomplete(trimmed, maxItems = 5)
      autocompleteSuggestions = list
      showSuggestions = list.isNotEmpty()
    }
  }

  val smartLink = remember(queryField.text) { DiscoverySmartLink.detect(queryField.text) }

  var webBrowserExpanded by remember { mutableStateOf(false) }
  var pendingWebUrl by remember { mutableStateOf("https://www.google.com") }

  Column(modifier = Modifier.fillMaxSize()) {
    if (activeTab == 2) {
      com.example.flagship.WebStreamSnifferSheet(
        visible = true,
        initialUrl = pendingWebUrl,
        isExpanded = webBrowserExpanded,
        onToggleExpand = { webBrowserExpanded = !webBrowserExpanded },
        onPlayStream = { stream ->
          onPlayDirectLink(stream.url, stream.title)
        },
        onDismiss = { activeTab = 0 },
        modifier = Modifier.fillMaxSize(),
      )
      return@Column
    }
    // Ultra-compact single header row (~44.dp): pill tabs on left + Search (36.dp) & Close (36.dp) on right
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(44.dp)
        .padding(start = 8.dp, end = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier
          .weight(1f)
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CompactTabChip(
          label = if (activeSearchQuery.isNotBlank()) "Results" else "For You",
          selected = activeTab == 0,
          onClick = { activeTab = 0 },
        )
        CompactTabChip(
          label = "Up Next (${queue.size})",
          selected = activeTab == 1,
          onClick = { activeTab = 1 },
        )
        CompactTabChip(
          label = "Web",
          selected = activeTab == 2,
          onClick = { activeTab = 2 },
        )
      }
      Spacer(Modifier.width(4.dp))
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(36.dp)
          .clip(CircleShape)
          .background(
            when {
              isSearchExpanded -> Color(0x406366F1)
              activeSearchQuery.isNotBlank() -> Color(0x266366F1)
              else -> Color.Transparent
            },
          )
          .clickable {
            if (isSearchExpanded) {
              showSuggestions = false
              focusManager.clearFocus()
              keyboardController?.hide()
              isSearchExpanded = false
            } else {
              isSearchExpanded = true
            }
          },
      ) {
        Icon(
          imageVector = Icons.Rounded.Search,
          contentDescription = "Toggle search bar",
          tint = if (isSearchExpanded || activeSearchQuery.isNotBlank()) CinemaIndigo else Color.White,
          modifier = Modifier.size(19.dp),
        )
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(36.dp)
          .clip(CircleShape)
          .clickable(onClick = onDismiss),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = "Close Discovery",
          tint = Color.White,
          modifier = Modifier.size(19.dp),
        )
      }
    }

    // Collapsible Search Bar (hidden by default so content moves right up)
    AnimatedVisibility(
      visible = isSearchExpanded,
      enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
      exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 8.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(34.dp)
              .clip(CircleShape)
              .clickable {
                showSuggestions = false
                focusManager.clearFocus()
                keyboardController?.hide()
                isSearchExpanded = false
              },
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Collapse search bar",
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(Modifier.width(4.dp))
          Row(
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .clip(RoundedCornerShape(19.dp))
              .background(SubtleCard)
              .border(0.8.dp, Color(0x3394A3B8), RoundedCornerShape(19.dp))
              .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Search,
              contentDescription = null,
              tint = MutedText,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
              if (queryField.text.isEmpty()) {
                Text(
                  text = "Search songs, movies, or paste link...",
                  color = MutedText,
                  fontSize = 12.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              BasicTextField(
                value = queryField,
                onValueChange = { next -> queryField = next },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                cursorBrush = SolidColor(CinemaIndigo),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                  onSearch = {
                    keyboardController?.hide()
                    val link = DiscoverySmartLink.detect(queryField.text)
                    when (link) {
                      is DetectedSmartLink.YouTubeLink -> onPlayVideo(
                        YouTubeVideoItem(videoId = link.videoId, title = "YouTube (${link.videoId})"),
                      )
                      is DetectedSmartLink.DirectMediaLink -> onPlayDirectLink(link.url, link.label)
                      is DetectedSmartLink.WebPageLink -> {
                        pendingWebUrl = link.url
                        activeTab = 2
                      }
                      null -> runSearch(queryField.text)
                    }
                  },
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .focusRequester(searchFocusRequester),
              )
            }
            if (queryField.text.isNotEmpty()) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Clear",
                tint = MutedText,
                modifier = Modifier
                  .size(16.dp)
                  .clickable {
                    queryField = TextFieldValue("")
                    activeSearchQuery = ""
                    autocompleteSuggestions = emptyList()
                    showSuggestions = false
                  },
              )
            }
          }
        }

        // Smart Link 1-tap card
        if (smartLink != null) {
          SmartLinkBanner(
            link = smartLink,
            onPlayNow = {
              when (smartLink) {
                is DetectedSmartLink.YouTubeLink -> onPlayVideo(
                  YouTubeVideoItem(videoId = smartLink.videoId, title = "YouTube (${smartLink.videoId})"),
                )
                is DetectedSmartLink.DirectMediaLink -> onPlayDirectLink(smartLink.url, smartLink.label)
                is DetectedSmartLink.WebPageLink -> onPlayDirectLink(smartLink.url, smartLink.host)
              }
            },
            onQueue = {
              when (smartLink) {
                is DetectedSmartLink.WebPageLink -> {
                  pendingWebUrl = smartLink.url
                  activeTab = 2
                }
                is DetectedSmartLink.YouTubeLink -> onAddToQueue(
                  YouTubeVideoItem(
                    videoId = smartLink.videoId,
                    title = "YouTube (${smartLink.videoId})",
                  ),
                )
                is DetectedSmartLink.DirectMediaLink -> onAddToQueue(
                  YouTubeVideoItem(
                    videoId = "",
                    title = smartLink.label,
                    sourceUrl = smartLink.url,
                    isDirectUrl = true,
                  ),
                )
              }
            },
          )
        }

        // Live YouTube Autocomplete Suggestions (max 5 compact 1-line rows)
        if (showSuggestions && autocompleteSuggestions.isNotEmpty()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(Color(0xFF161E30))
              .border(0.6.dp, Color(0x2E6366F1), RoundedCornerShape(8.dp)),
          ) {
            autocompleteSuggestions.take(5).forEachIndexed { idx, suggestion ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable {
                    queryField = TextFieldValue(suggestion)
                    keyboardController?.hide()
                    runSearch(suggestion)
                  }
                  .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Search,
                  contentDescription = null,
                  tint = MutedText,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = suggestion,
                  color = Color(0xFFE2E8F0),
                  fontSize = 12.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (idx < autocompleteSuggestions.lastIndex) {
                HorizontalDivider(color = RowDivider, thickness = 0.5.dp)
              }
            }
          }
          Spacer(Modifier.height(4.dp))
        }
      }
    }

    // Visible Category Filter Chips Row directly below tabs
    if (activeTab == 0) {
      val categories = remember { listOf("All", "Movies", "Songs", "Cartoons", "Comedy", "Lofi", "Trending") }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        categories.forEach { cat ->
          val isSelected = selectedCategory == cat
          CompactTabChip(
            label = cat,
            selected = isSelected,
            onClick = {
              searchJob?.cancel()
              isLoadingMore = false
              loadMoreFailed = false
              hasMorePages = true
              selectedCategory = cat
              scope.launch { listState.animateScrollToItem(0) }
              if (cat == "All") {
                activeSearchQuery = ""
                val cachedAll = categoryCache["All"]
                if (!cachedAll.isNullOrEmpty()) {
                  videoItems = cachedAll
                  isLoading = false
                  errorText = null
                } else {
                  loadForYouBatch(resetList = true, advancePage = false)
                }
              } else {
                runSearch(
                  rawQuery = YouTubeDiscoveryService.categoryQueryFor(cat),
                  cacheCategoryKey = cat,
                )
              }
            },
          )
        }
      }
    }

    HorizontalDivider(color = RowDivider, thickness = 0.6.dp, modifier = Modifier.padding(top = 4.dp))

    // Content area
    if (activeTab == 0) {
      when {
        isLoading -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = CinemaIndigo, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
          }
        }
        errorText != null && videoItems.isEmpty() -> {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(text = errorText.orEmpty(), color = MutedText, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = SubtleCard,
              border = BorderStroke(0.8.dp, HandleBorder),
              modifier = Modifier.clickable {
                if (activeSearchQuery.isNotBlank()) runSearch(activeSearchQuery)
                else loadForYouBatch(resetList = true, advancePage = true)
              },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Tap to retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
              }
            }
          }
        }
        else -> {
          LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp),
          ) {
            itemsIndexed(
              items = videoItems,
              key = { index, item -> "vid_${item.videoId.ifBlank { item.sourceUrl.hashCode().toString() }}_$index" },
            ) { _, item ->
              CompactVideoRow(
                title = item.title,
                channel = item.channel,
                duration = item.durationText,
                thumbnailUrl = item.thumbnailUrl,
                isNowPlaying = item.videoId.isNotBlank() && item.videoId == currentVideoId,
                onPlay = { onPlayVideo(item) },
                onAdd = { onAddToQueue(item) },
              )
            }
            if (activeSearchQuery.isBlank() && hasMorePages && videoItems.size < maxForYouItems && (isLoadingMore || loadMoreFailed)) {
              item(key = "for_you_footer") {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  when {
                    isLoadingMore -> {
                      CircularProgressIndicator(
                        color = CinemaIndigo,
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    loadMoreFailed -> {
                      Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SubtleCard,
                        border = BorderStroke(0.7.dp, HandleBorder),
                        modifier = Modifier.clickable {
                          loadForYouBatch(resetList = false, advancePage = true)
                        },
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                          verticalAlignment = Alignment.CenterVertically,
                        ) {
                          Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                          )
                          Spacer(Modifier.width(5.dp))
                          Text("Load More", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    } else {
      if (queue.isEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.QueueMusic,
            contentDescription = null,
            tint = MutedText,
            modifier = Modifier.size(28.dp),
          )
          Spacer(Modifier.height(6.dp))
          Text("Up Next is empty", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Medium)
          Text("Tap + on any video to queue it together", color = MutedText, fontSize = 11.sp)
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp),
        ) {
          items(queue, key = { it.id }) { qItem ->
            CompactQueueRow(
              item = qItem,
              onPlay = { onPlayQueueItem(qItem) },
              onRemove = { onRemoveQueueItem(qItem.id) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CompactTabChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(15.dp),
    color = if (selected) Color(0x336366F1) else SubtleCard,
    border = BorderStroke(0.7.dp, if (selected) CinemaIndigo else Color(0x2294A3B8)),
    modifier = Modifier
      .height(30.dp)
      .clickable(onClick = onClick),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 10.dp),
    ) {
      Text(
        text = label,
        color = if (selected) Color.White else MutedText,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun SmartLinkBanner(
  link: DetectedSmartLink,
  onPlayNow: () -> Unit,
  onQueue: () -> Unit,
) {
  val label = when (link) {
    is DetectedSmartLink.YouTubeLink -> "YouTube link: ${link.videoId}"
    is DetectedSmartLink.DirectMediaLink -> "Direct stream: ${link.label}"
    is DetectedSmartLink.WebPageLink -> "Website: ${link.host}"
  }
  val primaryLabel = when (link) {
    is DetectedSmartLink.DirectMediaLink -> "⚡ Play"
    is DetectedSmartLink.WebPageLink -> "🎬 Main"
    is DetectedSmartLink.YouTubeLink -> "Play Link"
  }
  val secondaryLabel = when (link) {
    is DetectedSmartLink.WebPageLink -> "🌐 Web Tab"
    else -> "+ Queue"
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 10.dp, vertical = 4.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(Color(0x296366F1))
      .border(0.7.dp, HandleBorder, RoundedCornerShape(8.dp))
      .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(Icons.Rounded.Link, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(6.dp))
    Text(
      text = label,
      color = Color.White,
      fontSize = 11.5.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = primaryLabel,
      color = CinemaCoral,
      fontSize = 11.5.sp,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier
        .clip(RoundedCornerShape(6.dp))
        .clickable(onClick = onPlayNow)
        .padding(horizontal = 6.dp, vertical = 2.dp),
    )
    Text(
      text = secondaryLabel,
      color = Color(0xFFA5B4FC),
      fontSize = 11.5.sp,
      fontWeight = FontWeight.Medium,
      modifier = Modifier
        .clip(RoundedCornerShape(6.dp))
        .clickable(onClick = onQueue)
        .padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@Composable
private fun CompactVideoRow(
  title: String,
  channel: String,
  duration: String,
  thumbnailUrl: String,
  isNowPlaying: Boolean = false,
  onPlay: () -> Unit,
  onAdd: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(62.dp)
      .clip(RoundedCornerShape(8.dp))
      .then(
        if (isNowPlaying) {
          Modifier
            .background(Color(0x226366F1))
            .border(1.dp, CinemaIndigo, RoundedCornerShape(8.dp))
        } else {
          Modifier
        },
      )
      .clickable(onClick = onPlay)
      .padding(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .width(88.dp)
        .height(50.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(Color(0xFF1A2234)),
    ) {
      if (thumbnailUrl.isNotBlank()) {
        AsyncImage(
          model = thumbnailUrl,
          contentDescription = title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }
      if (isNowPlaying) {
        Text(
          text = "▶ Playing",
          color = Color.White,
          fontSize = 8.5.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(2.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(CinemaIndigo)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        )
      }
      val safeDuration = duration.takeIf { it.isNotBlank() && !it.contains("ago", ignoreCase = true) }.orEmpty()
      if (safeDuration.isNotBlank()) {
        val isLive = safeDuration.equals("LIVE", ignoreCase = true)
        Text(
          text = safeDuration,
          color = Color.White,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(3.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (isLive) Color(0xDCBE123C) else Color.Black.copy(alpha = 0.85f))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        )
      }
    }
    Spacer(Modifier.width(8.dp))
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = title,
        color = Color(0xFFF1F5F9),
        fontSize = 13.sp,
        lineHeight = 15.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        fontWeight = FontWeight.Medium,
      )
      if (channel.isNotBlank()) {
        Text(
          text = channel,
          color = MutedText,
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    IconButton(onClick = onPlay, modifier = Modifier.size(30.dp)) {
      Icon(
        imageVector = Icons.Rounded.PlayArrow,
        contentDescription = "Play now",
        tint = Color.White,
        modifier = Modifier.size(19.dp),
      )
    }
    IconButton(onClick = onAdd, modifier = Modifier.size(30.dp)) {
      Icon(
        imageVector = Icons.Rounded.Add,
        contentDescription = "Add to Up Next",
        tint = Color(0xFFA5B4FC),
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
private fun CompactQueueRow(
  item: SharedQueueItem,
  onPlay: () -> Unit,
  onRemove: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(62.dp)
      .clip(RoundedCornerShape(8.dp))
      .clickable(onClick = onPlay)
      .padding(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .width(88.dp)
        .height(50.dp)
        .clip(RoundedCornerShape(6.dp))
        .background(Color(0xFF1A2234)),
      contentAlignment = Alignment.Center,
    ) {
      if (item.thumbnailUrl.isNotBlank()) {
        AsyncImage(
          model = item.thumbnailUrl,
          contentDescription = item.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Icon(Icons.Rounded.Link, contentDescription = null, tint = MutedText, modifier = Modifier.size(18.dp))
      }
      if (item.duration.isNotBlank()) {
        Text(
          text = item.duration,
          color = Color.White,
          fontSize = 9.sp,
          fontWeight = FontWeight.Medium,
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(2.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xCC000000))
            .padding(horizontal = 3.dp, vertical = 1.dp),
        )
      }
    }
    Spacer(Modifier.width(8.dp))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
      Text(
        text = item.title,
        color = Color(0xFFF1F5F9),
        fontSize = 13.sp,
        lineHeight = 15.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        fontWeight = FontWeight.Medium,
      )
      val meta = listOfNotNull(
        item.channel.takeIf { it.isNotBlank() },
        item.addedBy.takeIf { it.isNotBlank() }?.let { "by $it" },
      ).joinToString(" • ")
      if (meta.isNotBlank()) {
        Text(text = meta, color = MutedText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    IconButton(onClick = onPlay, modifier = Modifier.size(30.dp)) {
      Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(19.dp))
    }
    IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
      Box(
        modifier = Modifier
          .size(22.dp)
          .clip(CircleShape)
          .background(Color(0x22FFFFFF)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = MutedText, modifier = Modifier.size(14.dp))
      }
    }
  }
}
