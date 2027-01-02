package com.example.ui.rsskit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.SwiftTheme

/**
 * In-app brand mark using the exact SwiftTunnel shield + lightning launcher icon
 * on a crisp white circular badge, with an active protection ring when VPN is connected.
 */
@Composable
fun RssBrandMark(
    isProtected: Boolean = false,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val ringColor = if (isProtected) {
        SwiftTheme.colors.success
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    }

    Surface(
        shape = CircleShape,
        color = Color(0xFFFDFFFE),
        border = BorderStroke(if (isProtected) 2.dp else 1.25.dp, ringColor),
        shadowElevation = if (isProtected) 4.dp else 1.dp,
        modifier = modifier.size(size)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color(0xFFFDFFFE))
                .padding((size.value * 0.08f).dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.swifttunnel_icon_white_1798808558445),
                contentDescription = "RSS SwiftTunnel icon",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

