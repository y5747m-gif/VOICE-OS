package com.faresblur.features.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faresblur.R
import com.faresblur.features.components.FaresBackground
import com.faresblur.features.components.FaresLogo
import com.faresblur.features.components.GhostButton
import com.faresblur.features.components.PrimaryButton
import com.faresblur.features.theme.AccentPrimary
import com.faresblur.features.theme.AccentSecondary
import com.faresblur.features.theme.BorderSubtle
import com.faresblur.features.theme.TextPrimary
import com.faresblur.features.theme.TextSecondary

private data class OnboardingPage(val titleRes: Int, val bodyRes: Int)

private val pages = listOf(
    OnboardingPage(R.string.onboarding_title_1, R.string.onboarding_body_1),
    OnboardingPage(R.string.onboarding_title_2, R.string.onboarding_body_2),
    OnboardingPage(R.string.onboarding_title_3, R.string.onboarding_body_3),
)

@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }

    FaresBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp, vertical = 34.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = stringResource(R.string.common_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    modifier = Modifier
                        .clickable { onFinished() }
                        .padding(8.dp),
                )
            }

            Spacer(Modifier.weight(0.35f))

            FaresLogo(modifier = Modifier.size(112.dp), animated = true)
            Spacer(Modifier.height(28.dp))

            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInHorizontally { it / 6 })
                        .togetherWith(fadeOut(tween(160)) + slideOutHorizontally { -it / 6 })
                },
                label = "onboarding-page",
            ) { pageIndex ->
                val page = pages[pageIndex]
                Column {
                    Text(
                        text = stringResource(page.titleRes),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(page.bodyRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        lineHeight = 23.sp,
                    )
                }
            }

            Spacer(Modifier.weight(0.65f))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                pages.indices.forEach { dot ->
                    Box(
                        modifier = Modifier
                            .height(3.dp)
                            .weight(if (dot == index) 2f else 1f)
                            .background(
                                if (dot <= index) AccentPrimary else BorderSubtle,
                                RoundedCornerShape(999.dp),
                            ),
                    )
                }
            }

            if (index == pages.lastIndex) {
                PrimaryButton(
                    text = stringResource(R.string.onboarding_get_started),
                    onClick = onFinished,
                )
            } else {
                PrimaryButton(
                    text = stringResource(R.string.common_continue),
                    onClick = { index += 1 },
                )
                Spacer(Modifier.height(10.dp))
                GhostButton(
                    text = stringResource(R.string.common_skip),
                    tone = com.faresblur.features.components.Tone.NEUTRAL,
                    onClick = onFinished,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_slogan),
                style = MaterialTheme.typography.labelSmall,
                color = AccentSecondary.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
