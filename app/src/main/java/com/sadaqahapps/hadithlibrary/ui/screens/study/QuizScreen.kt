package com.sadaqahapps.hadithlibrary.ui.screens.study

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.model.HadithWithContext
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.TopBarHomeButton
import com.sadaqahapps.hadithlibrary.ui.theme.LocalSadaqahColors
import com.sadaqahapps.hadithlibrary.ui.theme.LoraFontFamily
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahColors
import kotlinx.coroutines.launch

enum class QuizScopeType(val label: String) {
    COLLECTION("Collection & Book"),
    TOPIC("Topic"),
    BOOKMARKS("Bookmarked Hadiths"),
    FOLDER("Study Folder")
}

data class GeneratedQuizQuestion(
    val prompt: String,
    val excerpt: String,
    val options: List<String>,
    val correctOption: String,
    val sourceCitation: String
)

object VerifiedQuizGenerator {
    fun buildQuestions(pool: List<HadithWithContext>): List<GeneratedQuizQuestion> {
        if (pool.size < 2) return emptyList()
        val questions = mutableListOf<GeneratedQuizQuestion>()

        val narrators = pool.mapNotNull { it.narrator?.takeIf { n -> n.isNotBlank() } }.distinct()
        val collections = pool.map { it.collectionNameEnglish }.distinct()
        val references = pool.map { "${it.collectionNameEnglish} #${it.hadithNumber}" }.distinct()
        val translations = pool.mapNotNull { it.englishText?.take(140)?.takeIf { t -> t.isNotBlank() } }.distinct()

        pool.forEachIndexed { idx, h ->
            val citation = "${h.collectionNameEnglish} #${h.hadithNumber} (${h.bookTitleEnglish})"
            val excerpt = h.englishText?.take(220) ?: h.arabicText?.take(160) ?: return@forEachIndexed

            val questionAdded = when (idx % 5) {
                0 -> tryMissingPhraseQuestion(h, pool, citation)
                1 -> tryTranslationMatchQuestion(h, translations, citation)
                2 -> tryNarratorQuestion(h, narrators, excerpt, citation)
                3 -> tryCollectionQuestion(h, collections, excerpt, citation)
                else -> tryReferenceQuestion(h, references, excerpt, citation)
            } ?: tryNarratorQuestion(h, narrators, excerpt, citation)
                ?: tryMissingPhraseQuestion(h, pool, citation)
                ?: tryCollectionQuestion(h, collections, excerpt, citation)
                ?: tryReferenceQuestion(h, references, excerpt, citation)

            if (questionAdded != null) {
                questions.add(questionAdded)
            }
        }
        return questions.take(10)
    }

    private fun tryNarratorQuestion(
        h: HadithWithContext,
        narrators: List<String>,
        excerpt: String,
        citation: String
    ): GeneratedQuizQuestion? {
        val narrator = h.narrator?.takeIf { it.isNotBlank() } ?: return null
        if (narrators.size < 2) return null
        val distractors = narrators.filter { it != narrator }.shuffled().take(3)
        return GeneratedQuizQuestion(
            prompt = "Who narrated this hadith according to the installed record?",
            excerpt = excerpt,
            options = (distractors + narrator).shuffled(),
            correctOption = narrator,
            sourceCitation = citation
        )
    }

    private fun tryCollectionQuestion(
        h: HadithWithContext,
        collections: List<String>,
        excerpt: String,
        citation: String
    ): GeneratedQuizQuestion? {
        if (collections.size < 2) return null
        val distractors = collections.filter { it != h.collectionNameEnglish }.shuffled().take(3)
        return GeneratedQuizQuestion(
            prompt = "Which collection contains this hadith record?",
            excerpt = excerpt,
            options = (distractors + h.collectionNameEnglish).shuffled(),
            correctOption = h.collectionNameEnglish,
            sourceCitation = citation
        )
    }

    private fun tryReferenceQuestion(
        h: HadithWithContext,
        references: List<String>,
        excerpt: String,
        citation: String
    ): GeneratedQuizQuestion? {
        if (references.size < 2) return null
        val correctRef = "${h.collectionNameEnglish} #${h.hadithNumber}"
        val distractors = references.filter { it != correctRef }.shuffled().take(3)
        return GeneratedQuizQuestion(
            prompt = "Match this hadith excerpt to its verified reference:",
            excerpt = excerpt,
            options = (distractors + correctRef).shuffled(),
            correctOption = correctRef,
            sourceCitation = citation
        )
    }

    private fun tryTranslationMatchQuestion(
        h: HadithWithContext,
        translations: List<String>,
        citation: String
    ): GeneratedQuizQuestion? {
        val arabic = h.arabicText?.takeIf { it.isNotBlank() } ?: return null
        val correctEng = h.englishText?.take(140)?.takeIf { it.isNotBlank() } ?: return null
        val distractors = translations.filter { it != correctEng }.shuffled().take(3)
        if (distractors.isEmpty()) return null
        return GeneratedQuizQuestion(
            prompt = "Select the matching translation for this Arabic hadith:",
            excerpt = arabic.take(200),
            options = (distractors + correctEng).shuffled(),
            correctOption = correctEng,
            sourceCitation = citation
        )
    }

    private fun tryMissingPhraseQuestion(
        h: HadithWithContext,
        pool: List<HadithWithContext>,
        citation: String
    ): GeneratedQuizQuestion? {
        val text = h.englishText?.trim() ?: return null
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 8) return null
        val start = (words.size / 2) - 1
        val phrase = words.subList(start, (start + 3).coerceAtMost(words.size)).joinToString(" ")
        val masked = text.replaceFirst(phrase, "[ ______ ]")

        val otherPhrases = pool.filter { it.id != h.id }
            .mapNotNull { other ->
                val ow = other.englishText?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }
                if (ow != null && ow.size >= 6) {
                    ow.subList(ow.size / 2, (ow.size / 2 + 3).coerceAtMost(ow.size)).joinToString(" ")
                } else null
            }
            .distinct()
            .filter { it != phrase }
            .shuffled()
            .take(3)

        if (otherPhrases.isEmpty()) return null
        return GeneratedQuizQuestion(
            prompt = "Complete the missing phrase from this hadith:",
            excerpt = masked.take(240),
            options = (otherPhrases + phrase).shuffled(),
            correctOption = phrase,
            sourceCitation = citation
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuizScreen(
    collections: List<CollectionEntity>,
    repository: HadithRepository,
    onBackClick: () -> Unit,
    onHomeClick: (() -> Unit)? = null
) {
    val colors = LocalSadaqahColors.current
    val scope = rememberCoroutineScope()
    val folders by repository.observeAllFolders().collectAsState(initial = emptyList())
    val distinctTopics by repository.observeDistinctTopics().collectAsState(initial = emptyList())

    var scopeType by remember { mutableStateOf(QuizScopeType.COLLECTION) }
    var selectedCollectionId by remember { mutableStateOf(collections.firstOrNull()?.id) }
    var selectedBookId by remember { mutableStateOf<Long?>(null) }
    var selectedChapterId by remember { mutableStateOf<Long?>(null) }
    var selectedTopic by remember { mutableStateOf("") }
    var selectedFolderId by remember { mutableStateOf(folders.firstOrNull()?.id) }

    var books by remember { mutableStateOf<List<BookEntity>>(emptyList()) }
    var chapters by remember { mutableStateOf<List<ChapterEntity>>(emptyList()) }

    LaunchedEffect(selectedCollectionId) {
        selectedBookId = null
        selectedChapterId = null
        val cid = selectedCollectionId
        if (cid != null) {
            repository.observeBooksForCollection(cid).collect { books = it }
        } else {
            books = emptyList()
        }
    }

    LaunchedEffect(selectedBookId) {
        selectedChapterId = null
        val bid = selectedBookId
        if (bid != null) {
            repository.observeChaptersForBook(bid).collect { chapters = it }
        } else {
            chapters = emptyList()
        }
    }

    var questions by remember { mutableStateOf<List<GeneratedQuizQuestion>>(emptyList()) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var selectedAnswer by remember { mutableStateOf<String?>(null) }
    var score by remember { mutableIntStateOf(0) }
    var quizFinished by remember { mutableStateOf(false) }
    var emptyNotice by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = questions.isNotEmpty()) {
        questions = emptyList()
        quizFinished = false
    }

    fun startQuiz() {
        scope.launch {
            emptyNotice = null
            val pool = when (scopeType) {
                QuizScopeType.COLLECTION -> repository.getHadithsForQuiz(
                    collectionId = selectedCollectionId,
                    bookId = selectedBookId,
                    chapterId = selectedChapterId,
                    limit = 25
                )
                QuizScopeType.TOPIC -> repository.getHadithsForQuiz(
                    topic = selectedTopic,
                    limit = 25
                )
                QuizScopeType.BOOKMARKS -> repository.getHadithsForQuiz(bookmarksOnly = true, limit = 25)
                QuizScopeType.FOLDER -> repository.getHadithsForQuiz(folderId = selectedFolderId, limit = 25)
            }
            val built = VerifiedQuizGenerator.buildQuestions(pool)
            if (built.isEmpty()) {
                emptyNotice = "At least 2 installed hadiths with sufficient metadata in the chosen scope are needed to generate verified quiz questions."
            } else {
                questions = built
                currentIndex = 0
                selectedAnswer = null
                score = 0
                quizFinished = false
            }
        }
    }

    Scaffold(
        containerColor = colors.canvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Hadith Knowledge Quiz",
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = SadaqahColors.WarmIvory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = SadaqahColors.WarmIvory
                        )
                    }
                },
                actions = {
                    if (onHomeClick != null) {
                        TopBarHomeButton(onClick = onHomeClick)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SadaqahColors.ForestGreen)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (questions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Configure Verified Quiz",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Every question and answer is generated strictly from your installed offline database records.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuizScopeType.entries.forEach { st ->
                                FilterChip(
                                    selected = scopeType == st,
                                    onClick = { scopeType = st },
                                    label = { Text(st.label) }
                                )
                            }
                        }

                        if (scopeType == QuizScopeType.COLLECTION && collections.isNotEmpty()) {
                            Text("Collection", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = selectedCollectionId == null,
                                    onClick = { selectedCollectionId = null },
                                    label = { Text("All Installed") }
                                )
                                collections.forEach { col ->
                                    FilterChip(
                                        selected = selectedCollectionId == col.id,
                                        onClick = { selectedCollectionId = col.id },
                                        label = { Text(col.nameEnglish) }
                                    )
                                }
                            }
                            if (books.isNotEmpty()) {
                                Text("Book (Optional)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = selectedBookId == null,
                                        onClick = { selectedBookId = null },
                                        label = { Text("All Books") }
                                    )
                                    books.take(8).forEach { b ->
                                        FilterChip(
                                            selected = selectedBookId == b.id,
                                            onClick = { selectedBookId = b.id },
                                            label = { Text("${b.bookNumber}. ${b.titleEnglish}", maxLines = 1) }
                                        )
                                    }
                                }
                            }
                            if (chapters.isNotEmpty()) {
                                Text("Chapter (Optional)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = selectedChapterId == null,
                                        onClick = { selectedChapterId = null },
                                        label = { Text("All Chapters") }
                                    )
                                    chapters.take(8).forEach { ch ->
                                        FilterChip(
                                            selected = selectedChapterId == ch.id,
                                            onClick = { selectedChapterId = ch.id },
                                            label = { Text(ch.titleEnglish, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }

                        if (scopeType == QuizScopeType.TOPIC) {
                            if (distinctTopics.isEmpty()) {
                                Text("No topic tags found in installed datasets.", fontSize = 12.5.sp, color = colors.textMuted)
                            } else {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    distinctTopics.take(12).forEach { topic ->
                                        FilterChip(
                                            selected = selectedTopic == topic,
                                            onClick = { selectedTopic = topic },
                                            label = { Text(topic) }
                                        )
                                    }
                                }
                            }
                        }

                        if (scopeType == QuizScopeType.FOLDER && folders.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                folders.forEach { f ->
                                    FilterChip(
                                        selected = selectedFolderId == f.id,
                                        onClick = { selectedFolderId = f.id },
                                        label = { Text(f.name) }
                                    )
                                }
                            }
                        }

                        emptyNotice?.let {
                            Text(text = it, color = SadaqahColors.SemanticWarning, fontSize = 12.5.sp)
                        }

                        Button(
                            onClick = { startQuiz() },
                            colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quiz_start_button")
                        ) {
                            Text("Start Quiz")
                        }
                    }
                }
            } else if (quizFinished) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Quiz Complete",
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Score: $score / ${questions.size}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SadaqahColors.ForestGreen
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { questions = emptyList() },
                                colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                                modifier = Modifier.testTag("quiz_new_button")
                            ) {
                                Text("New Quiz")
                            }
                            OutlinedButton(onClick = onBackClick) {
                                Text("Done")
                            }
                        }
                    }
                }
            } else {
                val q = questions[currentIndex]
                Text(
                    text = "Question ${currentIndex + 1} of ${questions.size}",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary,
                    fontSize = 13.sp
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardIvory,
                    border = BorderStroke(1.dp, colors.cardBorderGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = q.prompt,
                            fontFamily = LoraFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = q.excerpt,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                q.options.forEach { option ->
                    val isChosen = selectedAnswer == option
                    val isCorrect = option == q.correctOption
                    val bgColor = when {
                        selectedAnswer == null -> colors.cardIvory
                        isCorrect -> SadaqahColors.SageSurface
                        isChosen -> SadaqahColors.SemanticDanger.copy(alpha = 0.12f)
                        else -> colors.cardIvory
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = selectedAnswer == null) {
                                selectedAnswer = option
                                if (option == q.correctOption) {
                                    score += 1
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(
                            1.dp,
                            if (selectedAnswer != null && isCorrect) SadaqahColors.SemanticSuccess else colors.cardBorder
                        )
                    ) {
                        Text(
                            text = option,
                            fontSize = 14.sp,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                if (selectedAnswer != null) {
                    Text(
                        text = "Verified Source: ${q.sourceCitation}",
                        fontSize = 12.sp,
                        color = SadaqahColors.ForestGreen
                    )
                    Button(
                        onClick = {
                            if (currentIndex < questions.lastIndex) {
                                currentIndex += 1
                                selectedAnswer = null
                            } else {
                                quizFinished = true
                                scope.launch {
                                    repository.recordQuizAttempt(
                                        scopeTitle = scopeType.label,
                                        totalQuestions = questions.size,
                                        correctAnswers = score
                                    )
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SadaqahColors.ForestGreen),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_next_button")
                    ) {
                        Text(if (currentIndex < questions.lastIndex) "Next Question" else "Finish & Save Result")
                    }
                }
            }
        }
    }
}
