package com.sadaqahapps.hadithlibrary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

enum class TopLevelTab(val label: String, val tag: String) {
    HOME("Home", "bottom_nav_home"),
    COLLECTIONS("Collections", "bottom_nav_collections"),
    FOLDERS("Folders", "bottom_nav_folders"),
    PROGRESS("Progress", "bottom_nav_progress"),
    MORE("More", "bottom_nav_more")
}

@Composable
fun TopBarHomeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = SadaqahColors.WarmIvory
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .testTag("top_bar_home_button")
            .semantics { contentDescription = "Home" }
    ) {
        HomeArchitectureIcon(size = 21.dp, tint = tint)
    }
}

@Composable
fun SadaqahBottomNavBar(
    selectedTab: TopLevelTab,
    onTabSelected: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SadaqahColors.ForestGreen,
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopLevelTab.entries.forEachIndexed { index, tab ->
                val isSelected = tab == selectedTab
                val itemTint = if (isSelected) SadaqahColors.MutedGold else SadaqahColors.WarmIvory.copy(alpha = 0.85f)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag(tab.tag)
                        .clickable { onTabSelected(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        when (tab) {
                            TopLevelTab.HOME -> HomeArchitectureIcon(size = 21.dp, tint = itemTint)
                            TopLevelTab.COLLECTIONS -> StackedBooksIcon(size = 21.dp, tint = itemTint)
                            TopLevelTab.FOLDERS -> FolderDuotoneIcon(size = 21.dp, tint = itemTint)
                            TopLevelTab.PROGRESS -> ProgressDomeIcon(size = 21.dp, tint = itemTint)
                            TopLevelTab.MORE -> MoreDotsIcon(size = 21.dp, tint = itemTint)
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            color = itemTint,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(2.dp)
                                .background(
                                    color = if (isSelected) SadaqahColors.MutedGold else Color.Transparent,
                                    shape = RoundedCornerShape(1.dp)
                                )
                        )
                    }
                }

                if (index < TopLevelTab.entries.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(SadaqahColors.WarmIvory.copy(alpha = 0.22f))
                    )
                }
            }
        }
    }
}
