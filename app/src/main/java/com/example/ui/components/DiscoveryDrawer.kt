package com.example.ui.components

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.cinema.SmartMediaBrain
import com.example.discovery.DISCOVERY_CATEGORIES
import com.example.discovery.SongTitleDeduplicator
import com.example.discovery.WebMovieAdBlocker
import com.example.discovery.YouTubeDiscoveryClient
import com.example.discovery.YouTubeVideoItem
import com.example.flagship.DetectedStream
import com.example.model.SharedQueueItem
import com.example.model.WatchMode
import com.example.player.SyncedWebPageHost
import com.example.player.WebPageHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val DrawerBg = Color(0xF50D0E14)
private val HandleBg = Color(0xD9161822)
private val HairlineBorder = Color(0x14FFFFFF)
private val IndigoBorder = Color(0x55818CF8)
private val IndigoAccent = Color(0xFF818CF8)
private val CardBg = Color(0xFF161822)
private val ActiveRowBg = Color(0xFF1E2235)
private val TextPrimary = Color(0xFFF3F6FC)
private val TextMuted = Color(0xFF94A3B8)
private val EmeraldBadge = Color(0xFF10B981)
private val ThumbPlaceholder = Color(0xFF1F2230)
private val ThumbScrimBrush = Brush.verticalGradient(
  colors = listOf(Color.Transparent, Color(0xB8000000)),
)

private const val DEFAULT_WEB_HOME_URL = "https://www.google.com"
private const val DEFAULT_WEB_HOME_TITLE = "Google"

private enum class DiscoveryTab(val label: String) {
  FOR_YOU("For You"),
  UP_NEXT("Up Next"),
  WEB("Web"),
}

private data class DetectedSmartLink(
  val url: String,
  val title: String,
  val watchMode: WatchMode,
  val mediaRef: String,
)

private const val SEARCH_HANDLE_PREFS_NAME = "cinesync_prefs"
private const val KEY_HANDLE_OFFSET_Y = "search_handle_offset_y_px"
private const val KEY_HANDLE_DOCKED_RIGHT = "search_handle_docked_right"

/**
 * Minimal, unobtrusive, draggable floating pill handle ("🔍"), defaulting to the LEFT edge.
 * Persists dragged Y offset and docked edge (left/right) in SharedPreferences (`cinesync_prefs`)
 * so it stays exactly where the user placed it across drawer toggles and app restarts.
 */
@Composable
fun FloatingSearchHandle(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val prefs = remember(context) {
    context.applicationContext.getSharedPreferences(SEARCH_HANDLE_PREFS_NAME, Context.MODE_PRIVATE)
  }
  var dragOffsetY by remember { mutableFloatStateOf(prefs.getFloat(KEY_HANDLE_OFFSET_Y, 0f)) }
  var dragOffsetX by remember { mutableFloatStateOf(0f) }
  var dockedRight by remember { mutableStateOf(prefs.getBoolean(KEY_HANDLE_DOCKED_RIGHT, false)) }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val maxOffsetYPx = with(density) { (maxHeight - 160.dp).coerceAtLeast(80.dp).toPx() / 2f }
    val widthPx = with(density) { maxWidth.toPx() }
    val pillShape = if (dockedRight) {
      RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
    } else {
      RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
    }
    val edgePadding = if (dockedRight) {
      Modifier.padding(end = 2.dp)
    } else {
      Modifier.padding(start = 2.dp)
    }

    Box(
      modifier = Modifier
        .align(if (dockedRight) Alignment.CenterEnd else Alignment.CenterStart)
        .then(edgePadding)
        .graphicsLayer {
          translationX = dragOffsetX
          translationY = dragOffsetY.coerceIn(-maxOffsetYPx, maxOffsetYPx)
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
                .putFloat(KEY_HANDLE_OFFSET_Y, clampedY)
                .putBoolean(KEY_HANDLE_DOCKED_RIGHT, nextDockedRight)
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
        .minimumInteractiveComponentSize()
        .alpha(0.76f)
        .clip(pillShape)
        .background(HandleBg)
        .border(
          width = 0.8.dp,
          color = IndigoBorder,
          shape = pillShape,
        )
        .clickable(onClick = onClick)
        .padding(
          start = if (dockedRight) 10.dp else 8.dp,
          end = if (dockedRight) 8.dp else 10.dp,
          top = 12.dp,
          bottom = 12.dp,
        )
        .testTag("floating_search_handle"),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.Search,
        contentDescription = "Open search and suggestions",
        tint = TextPrimary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
fun DiscoveryDrawerOverlay(
  visible: Boolean,
  isFullscreen: Boolean,
  currentVideoId: String,
  currentMediaTitle: String,
  sharedQueue: List<SharedQueueItem>,
  onDismiss: () -> Unit,
  onPlayItem: (SharedQueueItem) -> Unit,
  onQueueItem: (SharedQueueItem) -> Unit,
  onRemoveQueueItem: (String) -> Unit,
  onSyncWebPage: (url: String, title: String) -> Unit,
  onPlayDirectStream: (url: String, title: String) -> Unit,
  onPlayDirectStreamMeta: (DetectedStream) -> Unit = { stream ->
    onPlayDirectStream(stream.url, stream.title)
  },
  sessionWebTabUrl: String = DEFAULT_WEB_HOME_URL,
  sessionWebTabState: Bundle? = null,
  onUpdateWebTabUrl: (String) -> Unit = {},
  onSaveWebTabState: (Bundle) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  BackHandler(enabled = visible) { onDismiss() }

  val content = @Composable { panelModifier: Modifier ->
    DiscoveryDrawerContent(
      currentVideoId = currentVideoId,
      currentMediaTitle = currentMediaTitle,
      sharedQueue = sharedQueue,
      onDismiss = onDismiss,
      onPlayItem = onPlayItem,
      onQueueItem = onQueueItem,
      onRemoveQueueItem = onRemoveQueueItem,
      onSyncWebPage = onSyncWebPage,
      onPlayDirectStream = onPlayDirectStream,
      onPlayDirectStreamMeta = onPlayDirectStreamMeta,
      sessionWebTabUrl = sessionWebTabUrl,
      sessionWebTabState = sessionWebTabState,
      onUpdateWebTabUrl = onUpdateWebTabUrl,
      onSaveWebTabState = onSaveWebTabState,
      modifier = panelModifier,
    )
  }

  if (isFullscreen) {
    Box(modifier = modifier.fillMaxSize()) {
      if (visible) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onDismiss),
        )
      }
      AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
        modifier = Modifier.align(Alignment.CenterEnd),
      ) {
        content(
          Modifier
            .width(320.dp)
            .fillMaxHeight()
            .background(DrawerBg)
            .border(width = 0.8.dp, color = IndigoBorder),
        )
      }
    }
  } else {
    AnimatedVisibility(
      visible = visible,
      enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
      exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
      modifier = modifier,
    ) {
      content(
        Modifier
          .fillMaxSize()
          .background(DrawerBg)
          .border(width = 0.8.dp, color = IndigoBorder),
      )
    }
  }
}

@Composable
private fun DiscoveryDrawerContent(
  currentVideoId: String,
  currentMediaTitle: String,
  sharedQueue: List<SharedQueueItem>,
  onDismiss: () -> Unit,
  onPlayItem: (SharedQueueItem) -> Unit,
  onQueueItem: (SharedQueueItem) -> Unit,
  onRemoveQueueItem: (String) -> Unit,
  onSyncWebPage: (url: String, title: String) -> Unit,
  onPlayDirectStream: (url: String, title: String) -> Unit,
  onPlayDirectStreamMeta: (DetectedStream) -> Unit,
  sessionWebTabUrl: String,
  sessionWebTabState: Bundle?,
  onUpdateWebTabUrl: (String) -> Unit,
  onSaveWebTabState: (Bundle) -> Unit,
  modifier: Modifier = Modifier,
) {
  val client = remember { YouTubeDiscoveryClient() }
  val scope = rememberCoroutineScope()
  val focusManager = LocalFocusManager.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val searchFocusRequester = remember { FocusRequester() }

  var selectedTab by rememberSaveable { mutableStateOf(DiscoveryTab.FOR_YOU) }
  var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
  // Isolated local draft text state so playback ticks never cause cursor jumps.
  var searchDraft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(""))
  }
  var activeSearchQuery by rememberSaveable { mutableStateOf("") }
  var selectedCategory by rememberSaveable { mutableStateOf("All") }

  var autocompleteSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
  var autocompleteJob by remember { mutableStateOf<Job?>(null) }

  BackHandler(enabled = isSearchExpanded) {
    autocompleteSuggestions = emptyList()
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

  val categoryCache = remember { mutableStateMapOf<String, List<YouTubeVideoItem>>() }
  var videos by remember { mutableStateOf<List<YouTubeVideoItem>>(emptyList()) }
  var currentPage by remember { mutableIntStateOf(0) }
  var isLoading by remember { mutableStateOf(false) }
  var isLoadingMore by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }
  var fetchJob by remember { mutableStateOf<Job?>(null) }
  var activeRequestToken by remember { mutableIntStateOf(0) }
  var endReached by remember { mutableStateOf(false) }

  val smartLink by remember(searchDraft.text) {
    derivedStateOf { detectSmartLink(searchDraft.text) }
  }

  // Dynamic per-open + manual refresh rotation seeds (RAM-only, never persisted)
  val sessionOpenCount = remember { nextDiscoverySessionOpen() }
  var manualRefreshCount by remember { mutableIntStateOf(0) }

  // Cancel any in-flight HTTP fetches cleanly when drawer closes/disposes
  DisposableEffect(Unit) {
    onDispose {
      fetchJob?.cancel()
      autocompleteJob?.cancel()
    }
  }

  fun loadVideos(reset: Boolean, pageToLoad: Int = 0, forceRefresh: Boolean = false) {
    val isCategoryFetch = activeSearchQuery.isBlank()
    if (forceRefresh && isCategoryFetch) {
      manualRefreshCount += 1
    }
    val capturedRefresh = manualRefreshCount
    val categoryKey = if (selectedCategory == "All") {
      "All:$currentVideoId:${currentMediaTitle.trim().take(24)}:$sessionOpenCount:$capturedRefresh"
    } else if (capturedRefresh == 0) {
      selectedCategory
    } else {
      "$selectedCategory:$capturedRefresh"
    }

    if (reset) {
      fetchJob?.cancel()
      isLoadingMore = false
      if (!forceRefresh && isCategoryFetch && pageToLoad == 0) {
        val rawCached = categoryCache[categoryKey]
          ?: if (capturedRefresh == 0) client.getCachedCategory(selectedCategory) else null
        val cached = if (selectedCategory == "All" && !rawCached.isNullOrEmpty()) {
          val cleanTitle = currentMediaTitle.trim()
          rawCached.filter { item ->
            item.videoId != currentVideoId &&
              (cleanTitle.isEmpty() || !SongTitleDeduplicator.isSameSong(item.title, cleanTitle))
          }
        } else {
          rawCached
        }
        if (!cached.isNullOrEmpty()) {
          categoryCache[categoryKey] = cached
          videos = cached.distinctBy { it.videoId }
          currentPage = 0
          endReached = false
          isLoading = false
          isLoadingMore = false
          errorText = null
          return
        }
      }
      isLoading = true
      isLoadingMore = false
      errorText = null
      endReached = false
      if (forceRefresh) {
        categoryCache.remove(categoryKey)
        client.clearCategoryCache(selectedCategory)
      }
    } else {
      if (isLoading || isLoadingMore || endReached) return
      isLoadingMore = true
    }

    val token = activeRequestToken + 1
    activeRequestToken = token
    val capturedCategoryKey = categoryKey
    val capturedCategory = selectedCategory
    val capturedQuery = activeSearchQuery
    val capturedVideoId = currentVideoId
    val capturedTitle = currentMediaTitle

    fetchJob = scope.launch {
      try {
        val timedResult = withTimeoutOrNull(6_000L) {
          when {
            capturedQuery.isNotBlank() -> client.fetchSearch(capturedQuery, pageToLoad)
            capturedCategory == "All" -> client.fetchDiverseForYou(
              excludeVideoId = capturedVideoId,
              excludeTitle = capturedTitle,
              page = pageToLoad,
              sessionOpenCount = sessionOpenCount,
              manualRefreshCount = capturedRefresh,
            )
            else -> client.fetchCategory(
              category = capturedCategory,
              page = pageToLoad,
              refreshSeed = capturedRefresh + sessionOpenCount,
            )
          }
        }
        if (token != activeRequestToken) return@launch

        if (timedResult == null) {
          if (reset) {
            videos = emptyList()
            endReached = true
            errorText = "Took too long. Tap to retry."
          } else {
            // Stop pagination spinner permanently for this feed on timeout
            endReached = true
          }
        } else {
          timedResult.onSuccess { fetched ->
            if (reset) {
              val deduped = fetched.distinctBy { it.videoId }
              videos = deduped
              currentPage = pageToLoad
              endReached = deduped.isEmpty()
              if (deduped.isNotEmpty() && capturedQuery.isBlank() && pageToLoad == 0) {
                categoryCache[capturedCategoryKey] = deduped
                if (capturedRefresh == 0) client.putCachedCategory(capturedCategory, deduped)
              }
              errorText = if (deduped.isEmpty()) "No videos found. Tap to retry." else null
            } else {
              val existingIds = videos.mapTo(HashSet()) { it.videoId }
              val uniqueNew = fetched.filter { existingIds.add(it.videoId) }
              if (uniqueNew.isEmpty()) {
                endReached = true
              } else {
                videos = videos + uniqueNew
                currentPage = pageToLoad
              }
              errorText = null
            }
          }.onFailure {
            if (reset) {
              videos = emptyList()
              endReached = true
              errorText = "Could not load videos. Tap to retry."
            } else {
              // Stop pagination spinner on failure instead of looping forever
              endReached = true
            }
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

  // Initial load & reload on category / search change
  LaunchedEffect(selectedCategory, activeSearchQuery, currentVideoId) {
    if (selectedTab == DiscoveryTab.FOR_YOU) {
      loadVideos(reset = true, pageToLoad = 0)
    }
  }

  // 300ms debounced YouTube autocomplete
  LaunchedEffect(searchDraft.text) {
    autocompleteJob?.cancel()
    val q = searchDraft.text.trim()
    if (q.length < 2 || smartLink != null || q == activeSearchQuery) {
      autocompleteSuggestions = emptyList()
      return@LaunchedEffect
    }
    autocompleteJob = scope.launch {
      delay(300L)
      autocompleteSuggestions = client.fetchAutocomplete(q)
    }
  }

  fun submitSearch(rawQuery: String) {
    val clean = rawQuery.trim()
    autocompleteSuggestions = emptyList()
    focusManager.clearFocus()
    val link = detectSmartLink(clean)
    if (link != null) {
      onPlayItem(
        SharedQueueItem(
          id = link.mediaRef,
          title = link.title,
          channel = if (link.watchMode == WatchMode.YOUTUBE) "YouTube" else "Stream",
          durationText = "",
          sourceUrl = if (link.watchMode != WatchMode.YOUTUBE) link.url else "",
          watchMode = link.watchMode,
        ),
      )
      return
    }
    searchDraft = TextFieldValue(clean)
    activeSearchQuery = clean
    selectedTab = DiscoveryTab.FOR_YOU
  }

  Column(modifier = modifier) {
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
        DiscoveryTab.entries.forEach { tab ->
          val isSelected = tab == selectedTab
          val label = when (tab) {
            DiscoveryTab.FOR_YOU -> "For You"
            DiscoveryTab.UP_NEXT -> "Up Next (${sharedQueue.size})"
            DiscoveryTab.WEB -> "Web"
          }
          val tabBg by animateColorAsState(
            targetValue = if (isSelected) IndigoAccent.copy(alpha = 0.24f) else CardBg,
            animationSpec = tween(durationMillis = 160),
            label = "discovery_tab_bg",
          )
          val tabBorder by animateColorAsState(
            targetValue = if (isSelected) IndigoAccent else HairlineBorder,
            animationSpec = tween(durationMillis = 160),
            label = "discovery_tab_border",
          )
          Box(
            modifier = Modifier
              .height(30.dp)
              .clip(RoundedCornerShape(15.dp))
              .background(tabBg)
              .border(
                width = 1.dp,
                color = tabBorder,
                shape = RoundedCornerShape(15.dp),
              )
              .clickable { selectedTab = tab }
              .padding(horizontal = 10.dp)
              .testTag("discovery_tab_${tab.name.lowercase()}"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = label,
              color = if (isSelected) TextPrimary else TextMuted,
              fontSize = 12.sp,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      Spacer(Modifier.width(4.dp))
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(36.dp)
          .clip(CircleShape)
          .background(
            when {
              isSearchExpanded -> IndigoAccent.copy(alpha = 0.28f)
              activeSearchQuery.isNotBlank() -> IndigoAccent.copy(alpha = 0.16f)
              else -> Color.Transparent
            },
          )
          .clickable {
            if (isSearchExpanded) {
              autocompleteSuggestions = emptyList()
              focusManager.clearFocus()
              keyboardController?.hide()
              isSearchExpanded = false
            } else {
              isSearchExpanded = true
            }
          }
          .testTag("discovery_search_toggle_btn"),
      ) {
        Icon(
          Icons.Filled.Search,
          contentDescription = "Toggle search bar",
          tint = if (isSearchExpanded || activeSearchQuery.isNotBlank()) IndigoAccent else TextPrimary,
          modifier = Modifier.size(19.dp),
        )
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(36.dp)
          .clip(CircleShape)
          .clickable(onClick = onDismiss)
          .testTag("discovery_close_btn"),
      ) {
        Icon(
          Icons.Filled.Close,
          contentDescription = "Close search drawer",
          tint = TextPrimary,
          modifier = Modifier.size(19.dp),
        )
      }
    }

    // Collapsible Search Bar (hidden by default to maximize vertical space)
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
                autocompleteSuggestions = emptyList()
                focusManager.clearFocus()
                keyboardController?.hide()
                isSearchExpanded = false
              }
              .testTag("discovery_search_collapse_btn"),
          ) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Collapse search bar",
              tint = TextPrimary,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(Modifier.width(4.dp))
          Row(
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .clip(RoundedCornerShape(19.dp))
              .background(CardBg)
              .border(0.8.dp, IndigoBorder, RoundedCornerShape(19.dp))
              .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              Icons.Filled.Search,
              contentDescription = null,
              tint = TextMuted,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
              if (searchDraft.text.isEmpty()) {
                Text(
                  text = "Search songs, movies, or paste link...",
                  color = TextMuted,
                  fontSize = 12.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              BasicTextField(
                value = searchDraft,
                onValueChange = { searchDraft = it },
                textStyle = TextStyle(color = TextPrimary, fontSize = 12.5.sp),
                cursorBrush = SolidColor(IndigoAccent),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch(searchDraft.text) }),
                modifier = Modifier
                  .fillMaxWidth()
                  .focusRequester(searchFocusRequester)
                  .testTag("discovery_search_input"),
              )
            }
            if (searchDraft.text.isNotEmpty()) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .size(28.dp)
                  .clip(CircleShape)
                  .clickable {
                    searchDraft = TextFieldValue("")
                    activeSearchQuery = ""
                    autocompleteSuggestions = emptyList()
                  }
                  .testTag("discovery_search_clear"),
              ) {
                Icon(
                  Icons.Filled.Close,
                  contentDescription = "Clear search",
                  tint = TextMuted,
                  modifier = Modifier.size(15.dp),
                )
              }
            }
          }
        }

        // Smart link detection card
        smartLink?.let { link ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 4.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(ActiveRowBg)
              .border(0.8.dp, IndigoAccent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (link.watchMode == WatchMode.YOUTUBE) "YouTube link detected" else "Stream link detected",
                color = IndigoAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = link.url,
                color = TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = "▶ Play",
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(IndigoAccent)
                .clickable { submitSearch(link.url) }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
              text = "+ Queue",
              color = TextPrimary,
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(CardBg)
                .border(0.6.dp, IndigoBorder, RoundedCornerShape(8.dp))
                .clickable {
                  onQueueItem(
                    SharedQueueItem(
                      id = link.mediaRef,
                      title = link.title,
                      channel = if (link.watchMode == WatchMode.YOUTUBE) "YouTube" else "Stream",
                      durationText = "",
                      sourceUrl = if (link.watchMode != WatchMode.YOUTUBE) link.url else "",
                      watchMode = link.watchMode,
                    ),
                  )
                  searchDraft = TextFieldValue("")
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            )
          }
        }

        // 300ms debounced autocomplete dropdown (max 5 rows)
        if (autocompleteSuggestions.isNotEmpty()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 2.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(CardBg)
              .border(0.7.dp, IndigoBorder, RoundedCornerShape(10.dp)),
          ) {
            autocompleteSuggestions.take(5).forEachIndexed { idx, suggestion ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable { submitSearch(suggestion) }
                  .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  Icons.Filled.Search,
                  contentDescription = null,
                  tint = TextMuted,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = suggestion,
                  color = TextPrimary,
                  fontSize = 12.5.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (idx < autocompleteSuggestions.lastIndex) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.5.dp)
              }
            }
          }
        }
      }
    }

    HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.6.dp)

    when (selectedTab) {
      DiscoveryTab.FOR_YOU -> {
        ForYouTabContent(
          selectedCategory = selectedCategory,
          activeSearchQuery = activeSearchQuery,
          videos = videos,
          currentVideoId = currentVideoId,
          isLoading = isLoading,
          isLoadingMore = isLoadingMore,
          hasMorePages = !endReached,
          errorText = errorText,
          onSelectCategory = { cat ->
            fetchJob?.cancel()
            isLoadingMore = false
            endReached = false
            errorText = null
            selectedCategory = cat
            activeSearchQuery = ""
            searchDraft = TextFieldValue("")
          },
          onRefresh = { loadVideos(reset = true, pageToLoad = 0, forceRefresh = true) },
          onLoadMore = { loadVideos(reset = false, pageToLoad = currentPage + 1) },
          onPlayItem = { video -> onPlayItem(video.toQueueItem()) },
          onQueueItem = { video -> onQueueItem(video.toQueueItem()) },
          modifier = Modifier.weight(1f),
        )
      }
      DiscoveryTab.UP_NEXT -> {
        UpNextTabContent(
          queue = sharedQueue,
          onPlay = onPlayItem,
          onRemove = onRemoveQueueItem,
          modifier = Modifier.weight(1f),
        )
      }
      DiscoveryTab.WEB -> {
        WebMovieBrowserTab(
          sessionUrl = sessionWebTabUrl,
          sessionState = sessionWebTabState,
          onUpdateSessionUrl = onUpdateWebTabUrl,
          onSaveSessionState = onSaveWebTabState,
          onSyncWebPage = onSyncWebPage,
          onPlayDirectStream = onPlayDirectStream,
          onPlayDirectStreamMeta = onPlayDirectStreamMeta,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun ForYouTabContent(
  selectedCategory: String,
  activeSearchQuery: String,
  videos: List<YouTubeVideoItem>,
  currentVideoId: String,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  hasMorePages: Boolean,
  errorText: String?,
  onSelectCategory: (String) -> Unit,
  onRefresh: () -> Unit,
  onLoadMore: () -> Unit,
  onPlayItem: (YouTubeVideoItem) -> Unit,
  onQueueItem: (YouTubeVideoItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val shouldLoadMore by remember {
    derivedStateOf {
      val info = listState.layoutInfo
      val total = info.totalItemsCount
      val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
      total > 0 && lastVisible >= total - 4
    }
  }
  LaunchedEffect(shouldLoadMore, videos.size, hasMorePages, isLoading, isLoadingMore, errorText) {
    if (shouldLoadMore && hasMorePages && videos.isNotEmpty() && !isLoading && !isLoadingMore && errorText == null) {
      onLoadMore()
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      LazyRow(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(start = 10.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        itemsIndexed(
          items = DISCOVERY_CATEGORIES,
          key = { idx, cat -> "cat_${idx}_$cat" },
        ) { _, cat ->
          val active = activeSearchQuery.isBlank() && selectedCategory == cat
          val chipBg by animateColorAsState(
            targetValue = if (active) IndigoAccent else CardBg,
            animationSpec = tween(durationMillis = 160),
            label = "category_chip_bg",
          )
          val chipBorder by animateColorAsState(
            targetValue = if (active) IndigoAccent else HairlineBorder,
            animationSpec = tween(durationMillis = 160),
            label = "category_chip_border",
          )
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(16.dp))
              .background(chipBg)
              .border(
                width = 1.dp,
                color = chipBorder,
                shape = RoundedCornerShape(16.dp),
              )
              .clickable { onSelectCategory(cat) }
              .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = cat,
              color = if (active) Color.White else TextPrimary,
              fontSize = 11.5.sp,
              fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            )
          }
        }
      }
      IconButton(
        onClick = onRefresh,
        modifier = Modifier.testTag("discovery_refresh_btn"),
      ) {
        Icon(
          Icons.Filled.Refresh,
          contentDescription = "Refresh suggestions",
          tint = TextPrimary,
          modifier = Modifier.size(18.dp),
        )
      }
    }

    when {
      isLoading -> {
        val shimmerTransition = rememberInfiniteTransition(label = "yt_shimmer")
        val shimmerAlpha by shimmerTransition.animateFloat(
          initialValue = 0.35f,
          targetValue = 0.78f,
          animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
          ),
          label = "yt_shimmer_alpha",
        )
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          repeat(5) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardBg)
                .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                .padding(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .width(128.dp)
                  .height(72.dp)
                  .graphicsLayer { alpha = shimmerAlpha }
                  .clip(RoundedCornerShape(10.dp))
                  .background(ThumbPlaceholder),
              )
              Spacer(Modifier.width(10.dp))
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .height(12.dp)
                    .graphicsLayer { alpha = shimmerAlpha }
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
                )
                Box(
                  modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(12.dp)
                    .graphicsLayer { alpha = shimmerAlpha }
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.09f)),
                )
                Box(
                  modifier = Modifier
                    .fillMaxWidth(0.42f)
                    .height(10.dp)
                    .graphicsLayer { alpha = shimmerAlpha }
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.06f)),
                )
              }
            }
          }
        }
      }
      errorText != null -> {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Text(errorText, color = TextMuted, fontSize = 12.5.sp)
          Spacer(Modifier.height(10.dp))
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(10.dp))
              .background(IndigoAccent)
              .clickable(onClick = onRefresh)
              .padding(horizontal = 16.dp, vertical = 8.dp),
          ) {
            Text("Tap to retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
      videos.isEmpty() -> {
        Column(
          modifier = Modifier.fillMaxSize().clickable(onClick = onRefresh),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Text("No videos found. Tap to retry.", color = TextMuted, fontSize = 12.5.sp)
        }
      }
      else -> {
        val uniqueVideos = remember(videos) { videos.distinctBy { it.videoId } }
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(
            items = uniqueVideos,
            key = { item -> item.videoId },
            contentType = { "yt_card" },
          ) { item ->
            val isActive = item.videoId == currentVideoId
            YouTubeSuggestionRow(
              item = item,
              isPlaying = isActive,
              onPlay = { onPlayItem(item) },
              onQueue = { onQueueItem(item) },
            )
          }
          if (isLoadingMore && hasMorePages) {
            item(key = "loading_more_footer", contentType = "footer") {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(
                  color = IndigoAccent,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun YouTubeSuggestionRow(
  item: YouTubeVideoItem,
  isPlaying: Boolean,
  onPlay: () -> Unit,
  onQueue: () -> Unit,
) {
  val context = LocalContext.current
  val safeDuration = item.durationText.takeIf { it.isNotBlank() && !it.contains("ago", ignoreCase = true) }.orEmpty()
  val imageRequest = remember(context, item.thumbnailUrl) {
    ImageRequest.Builder(context)
      .data(item.thumbnailUrl)
      .size(320, 180)
      .crossfade(120)
      .build()
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(if (isPlaying) ActiveRowBg else CardBg)
      .border(
        width = 1.dp,
        color = if (isPlaying) IndigoAccent else HairlineBorder,
        shape = RoundedCornerShape(14.dp),
      )
      .clickable(onClick = onPlay)
      .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // 128x72 16:9 thumbnail with dark bottom gradient scrim + REAL duration pill ONLY
    Box(
      modifier = Modifier
        .width(128.dp)
        .height(72.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(ThumbPlaceholder),
    ) {
      AsyncImage(
        model = imageRequest,
        contentDescription = item.title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(28.dp)
          .align(Alignment.BottomCenter)
          .background(ThumbScrimBrush),
      )
      if (safeDuration.isNotBlank()) {
        Box(
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(5.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (item.isLive) Color(0xE0BE123C) else Color.Black.copy(alpha = 0.86f))
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
        ) {
          Text(
            text = safeDuration,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
        }
      }
      if (isPlaying) {
        Box(
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(5.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(IndigoAccent.copy(alpha = 0.94f))
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
        ) {
          Text(
            text = "Playing",
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }

    Spacer(Modifier.width(10.dp))

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = item.title,
        color = TextPrimary,
        fontSize = 12.8.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (item.channel.isNotBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier
              .size(5.dp)
              .clip(CircleShape)
              .background(if (isPlaying) IndigoAccent else TextMuted.copy(alpha = 0.65f)),
          )
          Spacer(Modifier.width(5.dp))
          Text(
            text = item.channel,
            color = TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    IconButton(onClick = onPlay) {
      Box(
        modifier = Modifier
          .size(32.dp)
          .clip(CircleShape)
          .background(if (isPlaying) IndigoAccent else IndigoAccent.copy(alpha = 0.88f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Filled.PlayArrow,
          contentDescription = "Play now",
          tint = Color.White,
          modifier = Modifier.size(18.dp),
        )
      }
    }
    IconButton(onClick = onQueue) {
      Box(
        modifier = Modifier
          .size(32.dp)
          .clip(CircleShape)
          .background(Color.White.copy(alpha = 0.05f))
          .border(1.dp, HairlineBorder, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = "Add to room queue",
          tint = TextPrimary,
          modifier = Modifier.size(17.dp),
        )
      }
    }
  }
}

@Composable
private fun UpNextTabContent(
  queue: List<SharedQueueItem>,
  onPlay: (SharedQueueItem) -> Unit,
  onRemove: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (queue.isEmpty()) {
    Box(
      modifier = modifier
        .fillMaxWidth()
        .padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "Shared queue is empty.\nTap + on any video to queue it up.",
        color = TextMuted,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
      )
    }
    return
  }
  LazyColumn(
    modifier = modifier.fillMaxWidth(),
    contentPadding = PaddingValues(8.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    itemsIndexed(
      items = queue,
      key = { idx, item -> "q_${idx}_${item.id}" },
    ) { _, item ->
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(CardBg)
          .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
          .clickable { onPlay(item) }
          .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .width(72.dp)
            .height(42.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black),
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
            Icon(
              Icons.Filled.PlayArrow,
              contentDescription = null,
              tint = IndigoAccent,
              modifier = Modifier.size(20.dp),
            )
          }
          if (item.durationText.isNotBlank()) {
            Box(
              modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(2.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.Black.copy(alpha = 0.85f))
                .padding(horizontal = 3.dp, vertical = 1.dp),
            ) {
              Text(item.durationText, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
          }
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.title,
            color = TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = item.channel.ifBlank { item.watchMode.label },
            color = TextMuted,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(onClick = { onRemove(item.id) }) {
          Icon(
            Icons.Filled.Close,
            contentDescription = "Remove from queue",
            tint = TextMuted,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun WebMovieBrowserTab(
  sessionUrl: String,
  sessionState: Bundle?,
  onUpdateSessionUrl: (String) -> Unit,
  onSaveSessionState: (Bundle) -> Unit,
  onSyncWebPage: (url: String, title: String) -> Unit,
  onPlayDirectStream: (url: String, title: String) -> Unit,
  onPlayDirectStreamMeta: (DetectedStream) -> Unit,
  modifier: Modifier = Modifier,
) {
  val handle = remember { WebPageHandle() }
  val initialUrl = remember { sessionUrl.ifBlank { DEFAULT_WEB_HOME_URL } }
  var currentUrl by remember { mutableStateOf(initialUrl) }
  var currentTitle by remember { mutableStateOf(DEFAULT_WEB_HOME_TITLE) }
  var urlDraft by remember { mutableStateOf(TextFieldValue(initialUrl)) }
  var detectedStreamUrl by remember { mutableStateOf("") }
  var detectedStreamMeta by remember { mutableStateOf<DetectedStream?>(null) }

  fun navigateTo(raw: String) {
    val clean = normalizeWebUrl(raw)
    if (clean.isBlank()) return
    currentUrl = clean
    urlDraft = TextFieldValue(clean)
    detectedStreamUrl = ""
    detectedStreamMeta = null
    onUpdateSessionUrl(clean)
    handle.forceLoadUrl(clean)
  }

  Column(modifier = modifier.fillMaxWidth()) {
    // Minimal single-row Google-style bar (strictly 40.dp height): Back, Forward, Home, URL/Search, Reload, Sync Page
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(40.dp)
        .padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .clickable { handle.goBack() },
      ) {
        Icon(
          Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Browser back",
          tint = TextPrimary,
          modifier = Modifier.size(16.dp),
        )
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .clickable { handle.goForward() },
      ) {
        Icon(
          Icons.AutoMirrored.Filled.ArrowForward,
          contentDescription = "Browser forward",
          tint = TextPrimary,
          modifier = Modifier.size(16.dp),
        )
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .clickable { navigateTo(DEFAULT_WEB_HOME_URL) }
          .testTag("web_tab_home_btn"),
      ) {
        Icon(
          Icons.Filled.Home,
          contentDescription = "Home (Google)",
          tint = TextPrimary,
          modifier = Modifier.size(16.dp),
        )
      }
      Box(
        modifier = Modifier
          .weight(1f)
          .height(32.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(CardBg)
          .border(0.7.dp, IndigoBorder, RoundedCornerShape(16.dp))
          .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
      ) {
        if (urlDraft.text.isEmpty()) {
          Text(
            text = "Search Google or enter URL",
            color = TextMuted,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        BasicTextField(
          value = urlDraft,
          onValueChange = { urlDraft = it },
          textStyle = TextStyle(color = TextPrimary, fontSize = 11.5.sp),
          singleLine = true,
          cursorBrush = SolidColor(IndigoAccent),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
          keyboardActions = KeyboardActions(onGo = { navigateTo(urlDraft.text) }),
          modifier = Modifier.fillMaxWidth(),
        )
      }
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(32.dp)
          .clip(CircleShape)
          .clickable { handle.reload() },
      ) {
        Icon(
          Icons.Filled.Refresh,
          contentDescription = "Reload browser",
          tint = TextPrimary,
          modifier = Modifier.size(17.dp),
        )
      }
      Box(
        modifier = Modifier
          .height(30.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(IndigoAccent)
          .clickable {
            val targetUrl = handle.currentUrl().ifBlank { currentUrl }
            onSyncWebPage(targetUrl, currentTitle.ifBlank { "Shared Web Page" })
          }
          .padding(horizontal = 9.dp)
          .testTag("web_tab_sync_page_btn"),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "🎬 Sync",
          color = Color.White,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }
    }

    if (detectedStreamUrl.isNotBlank()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 3.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(EmeraldBadge)
          .clickable {
            val meta = detectedStreamMeta
            if (meta != null) {
              onPlayDirectStreamMeta(
                meta.copy(title = currentTitle.ifBlank { meta.title.ifBlank { "Web Stream" } }),
              )
            } else {
              onPlayDirectStream(
                detectedStreamUrl,
                currentTitle.ifBlank { "Web Stream" },
              )
            }
          }
          .padding(vertical = 7.dp)
          .testTag("web_tab_play_stream_btn"),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "⚡ Play Stream on Both",
          color = Color.White,
          fontSize = 11.5.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    // Full-height Google / website WebView (session kept strictly in ViewModel RAM only)
    SyncedWebPageHost(
      url = currentUrl,
      handle = handle,
      showReloadPill = false,
      initialState = sessionState,
      onSaveState = onSaveSessionState,
      onUrlChanged = { u, t ->
        if (u.isNotBlank()) {
          currentUrl = u
          urlDraft = TextFieldValue(u)
          onUpdateSessionUrl(u)
        }
        if (t.isNotBlank()) currentTitle = t
      },
      onDirectStreamDetected = { streamUrl ->
        detectedStreamUrl = streamUrl
      },
      onDirectStreamDetectedMeta = { stream ->
        detectedStreamUrl = stream.url
        detectedStreamMeta = stream
      },
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
    )
  }
}

private var discoverySessionOpenCounter: Int = 0
private fun nextDiscoverySessionOpen(): Int {
  discoverySessionOpenCounter += 1
  return discoverySessionOpenCounter
}

private fun YouTubeVideoItem.toQueueItem(): SharedQueueItem = SharedQueueItem(
  id = videoId,
  title = title,
  channel = channel,
  durationText = durationText,
  watchMode = WatchMode.YOUTUBE,
)

private fun detectSmartLink(raw: String): DetectedSmartLink? {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return null
  val ytId = SmartMediaBrain.extractYouTubeVideoId(trimmed)
  if (!ytId.isNullOrBlank()) {
    return DetectedSmartLink(
      url = trimmed,
      title = "YouTube Video ($ytId)",
      watchMode = WatchMode.YOUTUBE,
      mediaRef = ytId,
    )
  }
  if (WebMovieAdBlocker.isDirectStreamUrl(trimmed)) {
    val fileLabel = trimmed.substringAfterLast('/').substringBefore('?').ifBlank { "Direct Stream" }
    return DetectedSmartLink(
      url = trimmed,
      title = fileLabel,
      watchMode = WatchMode.DIRECT_URL,
      mediaRef = trimmed,
    )
  }
  return null
}

private fun normalizeWebUrl(raw: String): String {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return ""
  return when {
    trimmed.startsWith("http://", ignoreCase = true) ||
      trimmed.startsWith("https://", ignoreCase = true) -> trimmed
    trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
    else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(trimmed, "UTF-8")
  }
}
