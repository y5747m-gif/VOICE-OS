package ai.faresblur.shield

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ai.faresblur.MainActivity
import ai.faresblur.R
import ai.faresblur.core.BlockCategory
import ai.faresblur.FaresBlurApplication
import ai.faresblur.ui.Glyph
import ai.faresblur.ui.composeFamily
import ai.faresblur.ui.Mark
import ai.faresblur.ui.Panel
import ai.faresblur.ui.ScrollPage
import ai.faresblur.ui.SectionTitle
import ai.faresblur.ui.BlurTheme

/**
 * Fallback block screen used when an overlay window cannot be drawn.
 * Shows the category only — never the matched text or an image.
 */
class BlockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val category = intent.getStringExtra(EXTRA_CATEGORY)
            ?.let { runCatching { BlockCategory.valueOf(it) }.getOrNull() } ?: BlockCategory.TEXT
        val font = (application as FaresBlurApplication).settings.state.value.font
        setContent {
            BlurTheme(dark = true, fontFamily = font.composeFamily()) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                    ScrollPage {
                        Panel {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Mark(Glyph.SHIELD, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary)
                                SectionTitle(stringResource(R.string.shield_blocked_title))
                                Text(
                                    stringResource(
                                        when (category) {
                                            BlockCategory.APP -> R.string.shield_blocked_msg_app
                                            BlockCategory.DOMAIN -> R.string.shield_blocked_msg_domain
                                            BlockCategory.TEXT -> R.string.shield_blocked_msg_text
                                            BlockCategory.IMAGE -> R.string.shield_blocked_msg_image
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    stringResource(R.string.shield_blocked_detail),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Button(onClick = { goHome() }, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.shield_action_home))
                                }
                                OutlinedButton(
                                    onClick = {
                                        startActivity(
                                            Intent(this@BlockActivity, MainActivity::class.java)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                        finish()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(stringResource(R.string.nav_shield)) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }
        finish()
    }

    companion object {
        const val EXTRA_CATEGORY = "shield_block_category"
    }
}
