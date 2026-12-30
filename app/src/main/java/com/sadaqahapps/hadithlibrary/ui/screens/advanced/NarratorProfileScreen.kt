package com.sadaqahapps.hadithlibrary.ui.screens.advanced

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.model.AssociatedHadithSanadItem
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorFullProfile
import com.sadaqahapps.hadithlibrary.data.local.model.NarratorRelationItem
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.NotoNaskhArabicFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NarratorProfileScreen(
    databaseId: Long,
    rawiExternalId: String,
    fallbackNameArabic: String,
    repository: AdvancedStudiesRepository,
    onBackClick: () -> Unit,
    onRelatedNarratorClick: (databaseId: Long, rawiExternalId: String, fallbackNameArabic: String) -> Unit,
    onAssociatedSanadClick: (databaseId: Long, hadithExternalId: String, sanadExternalId: String) -> Unit
) {
    val colors = LocalSadaqahColors.current
    val isOnlineSource = remember(databaseId) { repository.isOnlineDatabaseId(databaseId) }
    var profile by remember(databaseId, rawiExternalId) { mutableStateOf<NarratorFullProfile?>(null) }
    var isLoading by remember(databaseId, rawiExternalId) { mutableStateOf(true) }
    var loadError by remember(databaseId, rawiExternalId) { mutableStateOf<String?>(null) }
    var retryTick by remember(databaseId, rawiExternalId) { mutableIntStateOf(0) }
    var showGlossaryDialog by remember { mutableStateOf(false) }

    // Progressive-disclosure expansion states
    var expandIdentity by remember { mutableStateOf(true) }
    var expandBio by remember { mutableStateOf(true) }
    var expandTeachers by remember { mutableStateOf(false) }
    var expandStudents by remember { mutableStateOf(false) }
    var expandFamily by remember { mutableStateOf(false) }
    var expandAqwal by remember { mutableStateOf(true) }
    var expandAssociated by remember { mutableStateOf(false) }
    var expandExtraFields by remember { mutableStateOf(false) }

    LaunchedEffect(databaseId, rawiExternalId, retryTick) {
        isLoading = true
        loadError = null
        runCatching { repository.getNarratorProfile(databaseId, rawiExternalId, fallbackNameArabic) }
            .onSuccess { loaded ->
                profile = loaded
                if (loaded != null) {
                    expandBio = !loaded.biographyArabic.isNullOrBlank() || !loaded.biographyEnglish.isNullOrBlank()
                    expandAqwal = loaded.aqwal.isNotEmpty()
                }
            }
            .onFailure { err ->
                profile = null
                loadError = err.localizedMessage ?: "Failed to load narrator record."
            }
        isLoading = false
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Narrator Profile",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            color = SadaqahColors.WarmIvory
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(
                                text = "ترجمة الراوي",
                                fontFamily = NotoNaskhArabicFontFamily,
                                fontSize = 12.5.sp,
                                color = SadaqahColors.MutedGold
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("narrator_profile_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showGlossaryDialog = true },
                        modifier = Modifier.testTag("narrator_profile_glossary_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Hadith terms glossary",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        val loaded = profile
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = SadaqahColors.ForestGreen)
                }
            }

            loaded == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = loadError ?: "Unable to load narrator record from the selected source.",
                            color = if (loadError != null) SadaqahColors.SemanticDanger else colors.textSecondary,
                            fontSize = 14.sp
                        )
                        if (isOnlineSource) {
                            Button(
                                onClick = { retryTick++ },
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen)
                            ) {
                                Text("Retry", color = SadaqahColors.WarmIvory)
                            }
                        }
                    }
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Identity Header Banner
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = SadaqahColors.ForestGreen,
                                border = BorderStroke(1.2.dp, SadaqahColors.MutedGold),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                        Text(
                                            text = loaded.fullNameArabic,
                                            fontFamily = NotoNaskhArabicFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 21.sp,
                                            lineHeight = 32.sp,
                                            color = SadaqahColors.WarmIvory,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (!loaded.nameEnglish.isNullOrBlank()) {
                                        Text(
                                            text = loaded.nameEnglish,
                                            fontFamily = LoraFontFamily,
                                            fontSize = 14.sp,
                                            color = SadaqahColors.WarmIvory.copy(alpha = 0.9f)
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = SadaqahColors.WarmIvory.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = if (isOnlineSource) "Live Online" else "Offline Library",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = SadaqahColors.MutedGold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = SadaqahColors.WarmIvory.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = "ID #${loaded.externalId}",
                                                fontSize = 10.5.sp,
                                                color = SadaqahColors.WarmIvory.copy(alpha = 0.85f),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        if (loaded.isUnmatched || loaded.isStub) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = SadaqahColors.SemanticWarning.copy(alpha = 0.92f)
                                            ) {
                                                Text(
                                                    text = if (loaded.isUnmatched) "Unmatched Record" else "Stub Bio",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = SadaqahColors.WarmIvory,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Beginner help chips
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TermHelpChip(label = "Kunyah", termKey = "kunyah")
                                TermHelpChip(label = "Ṭabaqah", termKey = "tabaqah")
                                TermHelpChip(label = "Aqwāl", termKey = "aqwal")
                            }
                        }

                        // 1. Identity and Names (expanded by default)
                        item {
                            ExpandableResearchSection(
                                title = "Identity & Names | الاسم والكنية",
                                subtitle = "Kunyah, lineage, dates, generation & recorded flags",
                                expanded = expandIdentity,
                                onToggle = { expandIdentity = !expandIdentity },
                                testTag = "narrator_section_identity"
                            ) {
                                ProfileFieldRow("Full Arabic Name", loaded.fullNameArabic, isRtl = true)
                                ProfileFieldRow("English Name", loaded.nameEnglish)
                                ProfileFieldRow("Alternative Names", loaded.alternativeNames, isRtl = true)
                                ProfileFieldRow("Kunyah | الكنية", loaded.kunyah, isRtl = true)
                                ProfileFieldRow("Lineage / Nasab | النسب", loaded.lineage, isRtl = true)
                                ProfileFieldRow("Birth Date", loaded.birthDate)
                                ProfileFieldRow("Death Date", loaded.deathDate)
                                ProfileFieldRow("Generation (Ṭabaqah)", loaded.generationTabaqa)
                                ProfileFieldRow("Places / Regions", loaded.locationPlaces)
                                ProfileFieldRow("Recorded Grade (DB)", loaded.recordedGrade)
                                if (!loaded.tadlisFlag.isNullOrBlank()) {
                                    ProfileFieldRow("Tadlīs Flag", loaded.tadlisFlag)
                                }
                                if (!loaded.ikhtilatFlag.isNullOrBlank()) {
                                    ProfileFieldRow("Ikhtilāṭ Flag", loaded.ikhtilatFlag)
                                }
                                if (!loaded.identityMatchBasis.isNullOrBlank()) {
                                    ProfileFieldRow("Identity Match Basis", loaded.identityMatchBasis)
                                }
                                if (!loaded.sourceAttribution.isNullOrBlank()) {
                                    ProfileFieldRow("Dataset Attribution", loaded.sourceAttribution)
                                }
                                ProfileFieldRow("Source Reference", loaded.sourceReference)
                            }
                        }

                        // 2. Biography
                        item {
                            ExpandableResearchSection(
                                title = "Biography | الترجمة",
                                subtitle = "Original Arabic text & verified English if available",
                                expanded = expandBio,
                                onToggle = { expandBio = !expandBio },
                                testTag = "narrator_section_bio"
                            ) {
                                if (!loaded.biographyArabic.isNullOrBlank()) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                        Text(
                                            text = loaded.biographyArabic,
                                            fontFamily = NotoNaskhArabicFontFamily,
                                            fontSize = 15.5.sp,
                                            lineHeight = 27.sp,
                                            color = colors.arabicText,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "No narrative biography (tarjama) column exists in Hadith KG. All structured biographical fields recorded for this narrator are shown in Identity & Names above.",
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        color = colors.textMuted
                                    )
                                }
                                HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))
                                if (!loaded.biographyEnglish.isNullOrBlank()) {
                                    Text(
                                        text = loaded.biographyEnglish,
                                        fontFamily = LoraFontFamily,
                                        fontSize = 13.5.sp,
                                        lineHeight = 21.sp,
                                        color = colors.textPrimary
                                    )
                                } else {
                                    Text(
                                        text = "Verified English biography not available in source.",
                                        fontSize = 12.sp,
                                        color = colors.textMuted
                                    )
                                }
                            }
                        }

                        // 3. Teachers
                        item {
                            ExpandableResearchSection(
                                title = "Teachers | الشيوخ",
                                subtitle = "Narrators this person transmitted from",
                                badgeText = loaded.teachers.size.toString(),
                                expanded = expandTeachers,
                                onToggle = { expandTeachers = !expandTeachers },
                                testTag = "narrator_section_teachers"
                            ) {
                                RelationsListBody(
                                    items = loaded.teachers,
                                    databaseId = loaded.databaseId,
                                    emptyMessage = "Not available in Hadith KG. The database has no structured teacher/student table, and relationships are never inferred from sanad chains.",
                                    onNarratorClick = onRelatedNarratorClick
                                )
                            }
                        }

                        // 4. Students
                        item {
                            ExpandableResearchSection(
                                title = "Students | التلاميذ",
                                subtitle = "Narrators who transmitted from this person",
                                badgeText = loaded.students.size.toString(),
                                expanded = expandStudents,
                                onToggle = { expandStudents = !expandStudents },
                                testTag = "narrator_section_students"
                            ) {
                                RelationsListBody(
                                    items = loaded.students,
                                    databaseId = loaded.databaseId,
                                    emptyMessage = "Not available in Hadith KG. The database has no structured teacher/student table, and relationships are never inferred from sanad chains.",
                                    onNarratorClick = onRelatedNarratorClick
                                )
                            }
                        }

                        // 5. Family (only when present)
                        if (loaded.familyMembers.isNotEmpty() || !loaded.familyInfo.isNullOrBlank()) {
                            item {
                                ExpandableResearchSection(
                                    title = "Family | الأسرة",
                                    badgeText = loaded.familyMembers.size.takeIf { it > 0 }?.toString(),
                                    expanded = expandFamily,
                                    onToggle = { expandFamily = !expandFamily },
                                    testTag = "narrator_section_family"
                                ) {
                                    if (!loaded.familyInfo.isNullOrBlank()) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                            Text(
                                                text = loaded.familyInfo,
                                                fontFamily = NotoNaskhArabicFontFamily,
                                                fontSize = 14.5.sp,
                                                lineHeight = 24.sp,
                                                color = colors.arabicText,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    if (loaded.familyMembers.isNotEmpty()) {
                                        RelationsListBody(
                                            items = loaded.familyMembers,
                                            databaseId = loaded.databaseId,
                                            onNarratorClick = onRelatedNarratorClick
                                        )
                                    }
                                }
                            }
                        }

                        // 6. Scholarly Evaluations (Aqwāl)
                        item {
                            ExpandableResearchSection(
                                title = "Scholarly Evaluations | أقوال العلماء",
                                subtitle = "Individual Jarḥ wa Taʿdīl statements preserved verbatim",
                                badgeText = loaded.aqwal.size.toString(),
                                expanded = expandAqwal,
                                onToggle = { expandAqwal = !expandAqwal },
                                testTag = "narrator_section_aqwal"
                            ) {
                                if (!loaded.availabilityNote.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = SadaqahColors.SemanticWarning.copy(alpha = 0.12f),
                                        border = BorderStroke(0.8.dp, SadaqahColors.SemanticWarning.copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = loaded.availabilityNote,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.textPrimary,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }

                                if (loaded.aqwal.isEmpty()) {
                                    Text(
                                        text = "No individual scholarly statements (Aqwāl) are recorded for this narrator in the loaded source.",
                                        fontSize = 12.5.sp,
                                        color = colors.textMuted
                                    )
                                } else {
                                    val missingSourceRefs = loaded.aqwal.all { it.sourceReference.isNullOrBlank() }
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (missingSourceRefs) {
                                            Text(
                                                text = "Critic names are resolved from the original source scholars table (alems). Per-statement book/page citations are not recorded in Hadith KG.",
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp,
                                                color = colors.textMuted
                                            )
                                        }
                                        if (loaded.aqwalTruncated) {
                                            Text(
                                                text = "Display capped — additional scholarly statements exist in the source database.",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = SadaqahColors.SemanticWarning
                                            )
                                        }
                                        loaded.aqwal.forEach { AqwalStatementCard(it) }
                                    }
                                }
                            }
                        }

                        // 7. Associated Hadiths & Sanads (interconnected back into Explore Sanads!)
                        item {
                            ExpandableResearchSection(
                                title = "Associated Hadiths & Sanads | الأحاديث المرتبطة",
                                subtitle = "Tap any narration to inspect this narrator's place in its chain",
                                badgeText = loaded.associatedHadiths.size.toString(),
                                expanded = expandAssociated,
                                onToggle = { expandAssociated = !expandAssociated },
                                testTag = "narrator_section_associated"
                            ) {
                                if (loaded.associatedHadiths.isEmpty()) {
                                    Text(
                                        text = loaded.availabilityNote?.takeIf { it.isNotBlank() }
                                            ?: "No linked hadiths/sanads recorded for this narrator ID in this library.",
                                        fontSize = 12.5.sp,
                                        color = colors.textMuted
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (loaded.associatedHadithsTruncated) {
                                            Text(
                                                text = "Showing a bounded slice of associated chains. Additional narrations exist for this rawi_id.",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = SadaqahColors.SemanticWarning
                                            )
                                        }
                                        loaded.associatedHadiths.forEach { assoc ->
                                            AssociatedHadithRow(
                                                item = assoc,
                                                onClick = {
                                                    onAssociatedSanadClick(
                                                        assoc.databaseId,
                                                        assoc.hadithExternalId,
                                                        assoc.sanadExternalId
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 8. Additional Recorded Source Fields (preserves raw columns honestly)
                        if (loaded.additionalFields.isNotEmpty()) {
                            item {
                                ExpandableResearchSection(
                                    title = "Recorded Source Fields | بيانات إضافية",
                                    subtitle = "Additional raw columns stored in the source record",
                                    badgeText = loaded.additionalFields.size.toString(),
                                    expanded = expandExtraFields,
                                    onToggle = { expandExtraFields = !expandExtraFields },
                                    testTag = "narrator_section_extra_fields"
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        loaded.additionalFields.forEach { (fieldKey, fieldValue) ->
                                            ProfileFieldRow(label = fieldKey, value = fieldValue)
                                        }
                                    }
                                }
                            }
                        }

                        item { Spacer(modifier = Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    if (showGlossaryDialog) {
        FullGlossaryDialog(onDismiss = { showGlossaryDialog = false })
    }
}

@Composable
private fun ProfileFieldRow(
    label: String,
    value: String?,
    isRtl: Boolean = false
) {
    val colors = LocalSadaqahColors.current
    val cleaned = value?.trim()?.takeIf { it.isNotEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textSecondary
        )
        if (cleaned == null) {
            Text(text = "Not available", fontSize = 12.5.sp, color = colors.textMuted)
        } else if (isRtl) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = cleaned,
                    fontFamily = NotoNaskhArabicFontFamily,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    color = colors.arabicText,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Text(text = cleaned, fontSize = 13.5.sp, lineHeight = 19.sp, color = colors.textPrimary)
        }
        HorizontalDivider(
            color = colors.cardBorder.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun RelationsListBody(
    items: List<NarratorRelationItem>,
    databaseId: Long,
    emptyMessage: String = "Not recorded in source.",
    onNarratorClick: (databaseId: Long, rawiExternalId: String, fallbackNameArabic: String) -> Unit
) {
    val colors = LocalSadaqahColors.current
    if (items.isEmpty()) {
        Text(text = emptyMessage, fontSize = 12.5.sp, lineHeight = 18.sp, color = colors.textMuted)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { idx, rel ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable(enabled = !rel.relatedExternalId.isNullOrBlank()) {
                        rel.relatedExternalId?.let { id ->
                            onNarratorClick(databaseId, id, rel.nameArabic)
                        }
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = rel.nameArabic,
                            fontFamily = NotoNaskhArabicFontFamily,
                            fontSize = 15.sp,
                            color = colors.arabicText,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (!rel.nameEnglish.isNullOrBlank()) {
                        Text(text = rel.nameEnglish, fontSize = 12.sp, color = colors.textSecondary)
                    }
                }
                if (!rel.relatedExternalId.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open narrator",
                        tint = colors.textSecondary
                    )
                }
            }
            if (idx < items.lastIndex) {
                HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun AssociatedHadithRow(
    item: AssociatedHadithSanadItem,
    onClick: () -> Unit
) {
    val colors = LocalSadaqahColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.canvasBackground,
        border = BorderStroke(0.8.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("assoc_hadith_${item.hadithExternalId}_${item.sanadExternalId}")
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val meta = listOfNotNull(
                    item.collectionName,
                    item.hadithNumber?.let { "Hadith #$it" },
                    "Chain pos ${item.narratorPositionInChain}"
                ).joinToString(" · ")
                Text(
                    text = meta,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (colors.isDark) colors.goldAccent else SadaqahColors.ForestGreen
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(
                        text = item.matnPreviewArabic,
                        fontFamily = NotoNaskhArabicFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = colors.arabicText,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open associated sanad",
                tint = colors.textSecondary
            )
        }
    }
}
