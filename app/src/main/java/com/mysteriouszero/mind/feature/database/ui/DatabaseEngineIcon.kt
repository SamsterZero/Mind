package com.mysteriouszero.mind.feature.database.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mysteriouszero.mind.R

@Composable
fun DatabaseEngineIcon(
    engineId: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val drawableRes = when (engineId.lowercase()) {
        "sqlite" -> R.drawable.ic_db_sqlite
        "postgres", "postgresql" -> R.drawable.ic_db_postgres
        "mysql" -> R.drawable.ic_db_mysql
        "mariadb" -> R.drawable.ic_db_mariadb
        else -> null
    }
    if (drawableRes != null) {
        val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        if (isDarkSurface) {
            Box(
                modifier = modifier
                    .size(size + 4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFFF1F5F9))
                    .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = contentDescription,
                    modifier = Modifier.size(size),
                )
            }
        } else {
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = contentDescription,
                modifier = modifier.size(size),
            )
        }
    } else {
        Icon(
            imageVector = Icons.Rounded.Storage,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(size),
        )
    }
}
