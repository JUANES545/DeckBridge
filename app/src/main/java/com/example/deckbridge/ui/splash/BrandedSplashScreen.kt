package com.example.deckbridge.ui.splash

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deckbridge.R

private val splashBackground = Brush.verticalGradient(
    listOf(Color(0xFF06030C), Color(0xFF14082A), Color(0xFF06030C)),
)

@Composable
fun BrandedSplashScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().background(splashBackground).padding(bottom = 48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.deckbridge),
            contentDescription = null,
            modifier = Modifier.size(132.dp),
        )
        Spacer(Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.splash_tagline),
            color = Color(0xFFB8A4E8),
            fontSize = 22.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = 6.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.app_name),
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            textAlign = TextAlign.Center,
        )
    }
}
