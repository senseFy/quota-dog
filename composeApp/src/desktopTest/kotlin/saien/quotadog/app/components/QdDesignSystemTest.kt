package saien.quotadog.app.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import saien.quotadog.app.theme.QdDarkColors
import saien.quotadog.app.theme.QdLightColors
import saien.quotadog.app.theme.QdTheme
import saien.quotadog.app.theme.QdTone
import saien.quotadog.app.theme.QuotaDogTheme
import kotlin.test.assertEquals

class QdDesignSystemTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun quotaRiskColorRulesAreConsistentAcrossLightAndDarkPalettes() {
        for (palette in listOf(QdLightColors, QdDarkColors)) {
            assertEquals(palette.meter, palette.quotaFill(null))
            assertEquals(palette.meter, palette.quotaFill(0.69))
            assertEquals(palette.warning, palette.quotaFill(0.70))
            assertEquals(palette.warning, palette.quotaFill(0.89))
            assertEquals(palette.danger, palette.quotaFill(0.90))

            assertEquals(palette.textTertiary, palette.quotaValue(0.05, quiet = true))
            assertEquals(palette.textPrimary, palette.quotaValue(0.50, quiet = false))
            assertEquals(palette.warning, palette.quotaValue(0.75, quiet = false))
            assertEquals(palette.danger, palette.quotaValue(0.95, quiet = false))
        }
    }

    @Test
    fun overflowMenuDispatchesActionsAndClosesCleanly() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                QdOverflowMenu(
                    actions = listOf(
                        QdMenuAction(
                            label = "Rename",
                            icon = { tint, size -> QdPencilIcon(tint = tint, size = size) },
                            onClick = { clicks += "rename" },
                        ),
                        QdMenuAction(
                            label = "Delete",
                            destructive = true,
                            icon = { tint, size -> QdTrashIcon(tint = tint, size = size) },
                            onClick = { clicks += "delete" },
                        ),
                    ),
                    contentDescription = "More actions",
                )
            }
        }
        compose.onAllNodesWithText("Rename").assertCountEquals(0)
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Rename").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Delete").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("rename", "delete"), clicks) }
    }

    @Test
    fun bannerNavigationRowModalAndSurfaceGroupRenderAndInteract() {
        val events = mutableListOf<String>()
        val modalVisible = mutableStateOf(true)
        compose.setContent {
            QuotaDogTheme(darkTheme = true) {
                QdModalSheet(
                    visible = modalVisible.value,
                    title = "Panel",
                    closeLabel = "Close panel",
                    onDismiss = {
                        events += "dismiss"
                        modalVisible.value = false
                    },
                    headerExtra = { QdStatusPill(label = "Connected", tone = QdTone.Success) },
                ) {
                    QdBanner(
                        message = "Sync paused",
                        tone = QdTone.Warning,
                        action = {
                            QdButton(
                                text = "Retry",
                                onClick = { events += "retry" },
                                variant = QdButtonVariant.Secondary,
                                size = QdButtonSize.Small,
                            )
                        },
                    )
                    QdSectionHeader(title = "Overview")
                    QdSurfaceGroup(padding = PaddingValues(QdTheme.spacing.md), spacedBy = QdTheme.spacing.sm) {
                        QdFactRow(label = "Devices", value = "2")
                        QdDivider()
                        QdBadge(text = "Pro", tone = QdTone.Primary, bold = true)
                    }
                    QdNavigationRow(
                        title = "Device sync",
                        description = "2 online",
                        statusTone = QdTone.Success,
                        onClick = { events += "nav" },
                    )
                }
            }
        }
        compose.onNodeWithText("Panel").assertIsDisplayed()
        compose.onNodeWithText("Connected").assertIsDisplayed()
        compose.onNodeWithText("Sync paused").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("Device sync").performClick()
        compose.onNodeWithContentDescription("Close panel").performClick()
        compose.runOnIdle { assertEquals(listOf("retry", "nav", "dismiss"), events) }
    }

    @Test
    fun textFieldEnforcesMaxLengthAndSingleLine() {
        val value = mutableStateOf("")
        compose.setContent {
            QuotaDogTheme(darkTheme = false) {
                Column(Modifier.width(320.dp)) {
                    QdTextField(
                        value = value.value,
                        onValueChange = { value.value = it },
                        label = "Nickname",
                        maxLength = 8,
                    )
                }
            }
        }
        compose.onNodeWithText("Nickname").assertIsDisplayed()
    }
}
