/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.queue.component

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.paging.PagingData
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import paige.navic.R
import paige.navic.database.entity.QueueSong
import paige.navic.ui.component.common.ContentUnavailable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongList(
	modifier: Modifier,
	pagingData: Flow<PagingData<QueueSong>>,
	songCount: Int,
	sheetState: SheetState,
	setSheetGesturesEnabled: (Boolean) -> Unit,
	onRemove: (Int) -> Unit,
	onMove: (Int, Int) -> Unit,
	currentIndex: Int = -1,
	currentSongId: String? = null,
	isPaused: Boolean = true,
	downloadedSongs: Map<String, String> = emptyMap(),
	onPlay: (Int) -> Unit = {},
	selectionEnabled: Boolean = false,
	selectedIndices: Set<Int> = emptySet(),
	enabled: Boolean = true,
	@StringRes emptyLabelRes: Int = R.string.info_no_queue,
	@StringRes removeLabelRes: Int = R.string.action_remove_from_queue,
	header: (@Composable () -> Unit)? = null
) {
	if (songCount == 0) {
		Column(
			modifier = modifier,
			verticalArrangement = Arrangement.SpaceBetween
		) {
			header?.invoke()
			ContentUnavailable(
				label = stringResource(emptyLabelRes),
			)
		}
		return
	}

	val adapter = remember { SongPagingAdapter() }
	val headerState = rememberUpdatedState(header)

	LaunchedEffect(adapter, pagingData) {
		pagingData.collectLatest { adapter.submitData(it) }
	}

	SideEffect {
		adapter.update(
			currentIndex = currentIndex,
			totalCount = songCount,
			currentSongId = currentSongId,
			isPaused = isPaused,
			downloadedSongs = downloadedSongs,
			removeLabelRes = removeLabelRes,
			selectionEnabled = selectionEnabled,
			selectedIndices = selectedIndices,
			enabled = enabled,
			onPlay = onPlay,
			onRemove = onRemove,
			onMove = onMove
		)
	}

	AndroidView(
		modifier = modifier.clipToBounds(),
		factory = { context ->
			SongRecyclerView(context, sheetState, setSheetGesturesEnabled).apply {
				overScrollMode = View.OVER_SCROLL_NEVER
				itemAnimator = null
				layoutManager = LinearLayoutManager(context)
				isNestedScrollingEnabled = true
				clipToOutline = true
				addItemDecoration(object : RecyclerView.ItemDecoration() {
					override fun getItemOffsets(
						outRect: Rect,
						view: View,
						parent: RecyclerView,
						state: RecyclerView.State
					) {
						if (parent.getChildAdapterPosition(view) > 0) {
							outRect.top = (3 * resources.displayMetrics.density).toInt()
						}
					}
				})
				val headerAdapter = headerState.value?.let { _ ->
					adapter.headerCount = 1
					SongHeaderAdapter { headerState.value }
				}
				this.adapter = headerAdapter?.let { ConcatAdapter(it, adapter) } ?: adapter
				adapter.onDragStateChanged = { dragging ->
					isItemDragging = dragging
					parent?.requestDisallowInterceptTouchEvent(dragging)
					setSheetGesturesEnabled(!dragging)
				}
				val touchHelper = ItemTouchHelper(adapter.touchCallback)
				touchHelper.attachToRecyclerView(this)
				adapter.attachTouchHelper(touchHelper)
			}
		}
	)
}

// this almost helped me, almost...
// https://stackoverflow.com/questions/56012918/recyclerview-in-bottomsheet-not-working-as-expected
@SuppressLint("ViewConstructor")
private class SongRecyclerView @OptIn(ExperimentalMaterial3Api::class) constructor(
	context: android.content.Context,
	private val sheetState: SheetState,
	private val setSheetGesturesEnabled: (Boolean) -> Unit
) : RecyclerView(context) {
	private var lastY = 0f
	var isItemDragging = false

	override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
		if (isItemDragging) {
			parent?.requestDisallowInterceptTouchEvent(true)
			setSheetGesturesEnabled(false)
			return super.onInterceptTouchEvent(event)
		}

		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				lastY = event.y
				parent?.requestDisallowInterceptTouchEvent(
					canScrollVertically(-1) || canScrollVertically(1)
				)
			}

			MotionEvent.ACTION_MOVE -> {
				val draggingDown = event.y - lastY > 0
				lastY = event.y

				if (draggingDown && !canScrollVertically(-1)) {
					parent?.requestDisallowInterceptTouchEvent(false)
					setSheetGesturesEnabled(true)
				} else {
					setSheetGesturesEnabled(false)
				}
			}

			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
				parent?.requestDisallowInterceptTouchEvent(false)
		}
		return super.onInterceptTouchEvent(event)
	}

	@OptIn(ExperimentalMaterial3Api::class)
	override fun startNestedScroll(axes: Int, type: Int): Boolean =
		!isItemDragging && !sheetState.isAnimationRunning && super.startNestedScroll(axes, type)
}

private class SongHeaderAdapter(
	private val header: () -> (@Composable () -> Unit)?
) : RecyclerView.Adapter<SongHeaderAdapter.ViewHolder>() {
	override fun getItemCount() = 1

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
		ViewHolder(ComposeView(parent.context))

	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		holder.view.setContent {
			header()?.invoke()
		}
	}

	class ViewHolder(val view: ComposeView) : RecyclerView.ViewHolder(view)
}

private class SongPagingAdapter :
	PagingDataAdapter<QueueSong, SongPagingAdapter.ViewHolder>(SongDiff) {
	var onDragStateChanged: (Boolean) -> Unit = {}
	var headerCount = 0

	private var currentIndex = 0
	private var totalCount = 0
	private var currentSongId: String? = null
	private var isPaused = true
	private var downloadedSongs = emptyMap<String, String>()
	private var removeLabelRes = R.string.action_remove_from_queue
	private var selectionEnabled = false
	private var selectedIndices: Set<Int> = emptySet()
	private var enabled = true
	private var onPlay: (Int) -> Unit = {}
	private var onRemove: (Int) -> Unit = {}
	private var onMove: (Int, Int) -> Unit = { _, _ -> }
	private var scrollToCurrentPending = false

	// local order while dragging, paging can't be reordered in place
	private var dragItems: List<QueueSong>? = null
	private var dragStartPosition = RecyclerView.NO_POSITION
	private var draggingPosition = RecyclerView.NO_POSITION
	private var pendingMove: Pair<Int, Int>? = null
	private var touchHelper: ItemTouchHelper? = null
	private var recyclerView: RecyclerView? = null

	init {
		// the current song may only be known after the first page loads
		addOnPagesUpdatedListener {
			pendingMove?.let { [from, to] ->
				pendingMove = null
				notifyItemMoved(to, from)
				dragItems = null
				refreshBoundItems()
			}
			if (scrollToCurrentPending) scrollToCurrent()
		}
	}

	override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
		this.recyclerView = recyclerView
		if (scrollToCurrentPending) scrollToCurrent()
	}

	override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
		this.recyclerView = null
	}

	fun attachTouchHelper(touchHelper: ItemTouchHelper) {
		this.touchHelper = touchHelper
	}

	val touchCallback = object : ItemTouchHelper.SimpleCallback(
		ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
	) {
		override fun onMove(
			recyclerView: RecyclerView,
			viewHolder: RecyclerView.ViewHolder,
			target: RecyclerView.ViewHolder
		): Boolean {
			val from = viewHolder.bindingAdapterPosition
			val to = target.bindingAdapterPosition
			val items = dragItems
			if (!enabled || viewHolder !is ViewHolder || target !is ViewHolder ||
				from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION ||
				from == to || items == null
			) return false

			val mutableItems = items.toMutableList()
			mutableItems.add(to, mutableItems.removeAt(from))
			dragItems = mutableItems
			currentIndex = when (currentIndex) {
				from -> to
				in (from + 1)..to -> currentIndex - 1
				in to..<from -> currentIndex + 1
				else -> currentIndex
			}
			draggingPosition = to
			notifyItemMoved(from, to)
			refreshBoundItems()
			return true
		}

		override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
			super.onSelectedChanged(viewHolder, actionState)
			if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
				onDragStateChanged(true)
				dragStartPosition = viewHolder.bindingAdapterPosition
				draggingPosition = dragStartPosition
				dragItems = snapshot().filterNotNull()
				(viewHolder as? ViewHolder)?.isItemDragging = true
				viewHolder.itemView.elevation = 8f
			}
		}

		override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
			super.clearView(recyclerView, viewHolder)
			onDragStateChanged(false)
			viewHolder.itemView.elevation = 0f
			(viewHolder as? ViewHolder)?.isItemDragging = false

			val from = dragStartPosition
			val to = draggingPosition

			dragStartPosition = RecyclerView.NO_POSITION
			draggingPosition = RecyclerView.NO_POSITION

			if (from != RecyclerView.NO_POSITION && to != RecyclerView.NO_POSITION && from != to) {
				pendingMove = from to to
				onMove(from, to)
			} else {
				dragItems = null
				refreshBoundItems()
			}
		}

		override fun getAnimationDuration(
			recyclerView: RecyclerView,
			animationType: Int,
			animateDx: Float,
			animateDy: Float
		): Long = 0L

		override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
	}

	fun update(
		currentIndex: Int,
		totalCount: Int,
		currentSongId: String?,
		isPaused: Boolean,
		downloadedSongs: Map<String, String>,
		removeLabelRes: Int,
		selectionEnabled: Boolean,
		selectedIndices: Set<Int>,
		enabled: Boolean,
		onPlay: (Int) -> Unit,
		onRemove: (Int) -> Unit,
		onMove: (Int, Int) -> Unit
	) {
		this.onPlay = onPlay
		this.onRemove = onRemove
		this.onMove = onMove
		this.removeLabelRes = removeLabelRes

		val songChanged = this.currentSongId != currentSongId
		val stateChanged = this.currentIndex != currentIndex ||
			this.totalCount != totalCount ||
			this.isPaused != isPaused ||
			this.downloadedSongs != downloadedSongs ||
			this.selectedIndices != selectedIndices ||
			this.enabled != enabled
		this.currentIndex = currentIndex
		this.totalCount = totalCount
		this.currentSongId = currentSongId
		this.isPaused = isPaused
		this.downloadedSongs = downloadedSongs
		this.selectionEnabled = selectionEnabled
		this.selectedIndices = selectedIndices
		this.enabled = enabled

		if (stateChanged) refreshBoundItems()
		if (songChanged && currentIndex >= 0) {
			scrollToCurrentPending = true
			scrollToCurrent()
		}
	}

	private fun scrollToCurrent() {
		val recyclerView = recyclerView ?: return
		val count = itemCount
		if (count == 0) return
		scrollToCurrentPending = false
		val target = currentIndex.coerceIn(0, count - 1)
		recyclerView.post { recyclerView.scrollToPosition(target + headerCount) }
	}

	private fun songAt(position: Int): QueueSong? =
		dragItems?.getOrNull(position) ?: getItem(position)

	private fun refreshBoundItems() {
		val recyclerView = recyclerView ?: return
		for (i in 0 until recyclerView.childCount) {
			val holder = recyclerView.getChildViewHolder(recyclerView.getChildAt(i)) as? ViewHolder
				?: continue
			val position = holder.bindingAdapterPosition
			if (position == RecyclerView.NO_POSITION) continue
			holder.boundIndex = position
			holder.boundCount = totalCount
			holder.setPosition(position, currentIndex, isPaused)
			holder.isChecked = position in selectedIndices
			holder.isEnabled = enabled
			holder.isDownloaded = songAt(position)
				?.let { downloadedSongs.containsKey(it.id) } ?: false
		}
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
		val composeView = ComposeView(parent.context)
		return ViewHolder(composeView)
	}

	override fun onBindViewHolder(holder: ViewHolder, position: Int) {
		val song = songAt(position) ?: return
		holder.boundIndex = position
		holder.boundCount = totalCount
		holder.setPosition(position, currentIndex, isPaused)
		holder.isChecked = position in selectedIndices
		holder.isEnabled = enabled
		holder.isDownloaded = downloadedSongs.containsKey(song.id)
		holder.isItemDragging = draggingPosition == position
		holder.view.setContent {
			val liveIndex = holder.boundIndex.takeIf { it != RecyclerView.NO_POSITION } ?: position
			QueueScreenItem(
				index = liveIndex,
				count = holder.boundCount,
				song = song,
				isPlaying = holder.isPlaying,
				isSelected = holder.isSelected,
				isDragging = holder.isItemDragging,
				isSelectionEnabled = selectionEnabled,
				isChecked = holder.isChecked,
				enabled = holder.isEnabled,
				removeLabelRes = removeLabelRes,
				onDrag = {
					onDragStateChanged(true)
					touchHelper?.startDrag(holder)
				},
				onClick = {
					holder.bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION }
						?.let(onPlay)
				},
				onRemove = {
					holder.bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION }
						?.let(onRemove)
				},
				isDownloaded = holder.isDownloaded
			)
		}
	}

	class ViewHolder(val view: ComposeView) : RecyclerView.ViewHolder(view) {
		var boundIndex by mutableIntStateOf(RecyclerView.NO_POSITION)
		var boundCount by mutableIntStateOf(0)
		var isSelected by mutableStateOf(false)
		var isPlaying by mutableStateOf(false)
		var isDownloaded by mutableStateOf(false)
		var isChecked by mutableStateOf(false)
		var isEnabled by mutableStateOf(true)
		var isItemDragging by mutableStateOf(false)

		fun setPosition(position: Int, currentIndex: Int, isPaused: Boolean) {
			boundIndex = position
			isSelected = position == currentIndex
			isPlaying = position == currentIndex && !isPaused
		}
	}

	private companion object {
		val SongDiff = object : DiffUtil.ItemCallback<QueueSong>() {
			// ids can repeat in the queue, so identity is the whole row
			override fun areItemsTheSame(oldItem: QueueSong, newItem: QueueSong) =
				oldItem == newItem

			override fun areContentsTheSame(oldItem: QueueSong, newItem: QueueSong) =
				oldItem == newItem
		}
	}
}
