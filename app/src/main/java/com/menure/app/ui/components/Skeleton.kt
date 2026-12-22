package com.menure.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

private val ShimmerBase = Color(0xFF141414)
private val ShimmerHighlight = Color(0xFF282828)
private val SkeletonShape = RoundedCornerShape(8.dp)

@Composable
fun rememberShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerOffset",
    )
    return Brush.linearGradient(
        colors = listOf(ShimmerBase, ShimmerHighlight, ShimmerBase),
        start = Offset(progress - 350f, progress - 350f),
        end = Offset(progress, progress),
    )
}

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    brush: Brush = rememberShimmerBrush(),
    shape: Shape = SkeletonShape,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(brush),
    )
}

@Composable
fun HomeSkeleton(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        userScrollEnabled = false,
    ) {
        item {
            SkeletonBox(
                brush = brush,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .width(120.dp)
                    .height(28.dp),
            )
        }
        items(3) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(170.dp)
                        .height(18.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    userScrollEnabled = false,
                ) {
                    items(4) {
                        Column(modifier = Modifier.width(148.dp)) {
                            SkeletonBox(
                                brush = brush,
                                modifier = Modifier.size(148.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            SkeletonBox(
                                brush = brush,
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height(13.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            SkeletonBox(
                                brush = brush,
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(11.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GridSkeleton(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        userScrollEnabled = false,
        modifier = modifier.fillMaxSize(),
    ) {
        items(6) {
            Column {
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                )
                Spacer(modifier = Modifier.height(8.dp))
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(13.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(11.dp),
                )
            }
        }
    }
}

@Composable
fun TrackListSkeleton(
    itemCount: Int = 10,
    modifier: Modifier = Modifier,
) {
    val brush = rememberShimmerBrush()
    LazyColumn(
        contentPadding = PaddingValues(vertical = 8.dp),
        userScrollEnabled = false,
        modifier = modifier.fillMaxSize(),
    ) {
        items(itemCount) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(14.dp),
                    )
                    SkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(11.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .width(34.dp)
                        .height(12.dp),
                )
            }
        }
    }
}

@Composable
fun DetailSkeleton(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        userScrollEnabled = false,
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier.size(200.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .width(200.dp)
                        .height(22.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .width(130.dp)
                        .height(15.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .width(100.dp)
                            .height(40.dp),
                    )
                    SkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .width(128.dp)
                            .height(40.dp),
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
        items(6) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .width(22.dp)
                        .height(14.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(14.dp),
                    )
                    SkeletonBox(
                        brush = brush,
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(11.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                SkeletonBox(
                    brush = brush,
                    modifier = Modifier
                        .width(34.dp)
                        .height(12.dp),
                )
            }
        }
    }
}

@Composable
fun LyricsSkeleton(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    val widths = listOf(0.72f, 0.88f, 0.56f, 0.82f, 0.64f, 0.90f, 0.50f, 0.76f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(320.dp)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        widths.forEach { fraction ->
            SkeletonBox(
                brush = brush,
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(16.dp),
            )
        }
    }
}
