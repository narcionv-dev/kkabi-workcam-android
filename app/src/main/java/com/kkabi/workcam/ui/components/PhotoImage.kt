package com.kkabi.workcam.ui.components

import android.annotation.SuppressLint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.kkabi.workcam.R
import com.kkabi.workcam.storage.ThumbnailLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 파일 경로에서 축소 디코딩한 이미지를 보여준다. 사진이 없으면 자리표시자를 그린다. */
@SuppressLint("ProduceStateDoesNotAssignValue") // producer 안에서 value 를 할당한다(Compose lint 오탐)
@Composable
fun PhotoImage(
    path: String?,
    modifier: Modifier = Modifier,
    maxDimension: Int = 360,
    contentScale: ContentScale = ContentScale.Crop
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path, maxDimension) {
        value = if (path.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                ThumbnailLoader.get(path, maxDimension)?.asImageBitmap()
            }
        }
    }
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = null,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_photo_placeholder),
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
