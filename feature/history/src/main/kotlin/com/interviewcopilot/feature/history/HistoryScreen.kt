package com.interviewcopilot.feature.history

import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.interviewcopilot.core.ui.RichAnswerBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.selectedSession != null) {
        SessionDetailView(
            state = state,
            onBack = { viewModel.selectSession(null) },
            onGenerateScorecard = { viewModel.generateScorecard(state.selectedSession!!.id) }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Post-Interview Analytics & Coach",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        if (state.sessions.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No recorded sessions yet. Start listening in Teleprompter to record transcripts and coaching scorecards.",
                    color = Color(0xFF71717A),
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.sessions, key = { it.id }) { session ->
                    val dateStr = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                        .format(Date(session.startedAtMs))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0A0A0A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
                            .clickable { viewModel.selectSession(session.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.personaName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = "$dateStr • ${session.engineUsed.name}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(onClick = { viewModel.deleteSession(session.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete session", tint = Color(0xFFF87171))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionDetailView(
    state: HistoryUiState,
    onBack: () -> Unit,
    onGenerateScorecard: () -> Unit
) {
    val session = state.selectedSession ?: return
    val context = LocalContext.current
    val avgLatency = if (state.suggestions.isNotEmpty()) {
        state.suggestions.map { it.latencyMs }.average().toLong()
    } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column {
                    Text(session.personaName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (avgLatency != null) {
                        Text("Avg AI TTFB: ${avgLatency}ms • ${state.suggestions.size} answers", color = Color(0xFF34D399), fontSize = 11.sp)
                    }
                }
            }
            IconButton(onClick = {
                val report = buildString {
                    appendLine("InterviewCopilot Pro — ${session.personaName}")
                    state.scorecard?.let { sc ->
                        appendLine("Score: ${sc.overallScore}/100")
                        appendLine("Coach: ${sc.coachingAdvice}")
                    }
                    appendLine("\n--- Transcript ---")
                    state.turns.forEach { appendLine("[${it.speaker.name}] ${it.text}") }
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Interview Report: ${session.personaName}")
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                context.startActivity(Intent.createChooser(share, "Export Interview Report"))
            }) {
                Icon(Icons.Default.Share, contentDescription = "Export Session", tint = Color(0xFF38BDF8))
            }
        }

        Button(
            onClick = onGenerateScorecard,
            enabled = !state.isGeneratingScorecard,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399), contentColor = Color.Black)
        ) {
            if (state.isGeneratingScorecard) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                Text(" Generating Coach Scorecard…", fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Default.Analytics, contentDescription = null)
                Text(" Generate AI Scorecard & Filler Analysis", fontWeight = FontWeight.Bold)
            }
        }

        state.errorBanner?.let { err ->
            Text(err, color = Color(0xFFF87171), fontSize = 12.sp)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            state.scorecard?.let { card ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF031A13),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF065F46), RoundedCornerShape(14.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                ScoreRingGauge(score = card.overallScore)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Interview Score",
                                        color = Color(0xFF6EE7B7),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(card.coachingAdvice, color = Color.White, fontSize = 12.sp, lineHeight = 17.sp)
                                }
                            }

                            if (card.fillerWords.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Filler-Word Alerts:", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(
                                    text = card.fillerWords.joinToString(" • ") { "\"${it.word}\": ${it.count}x" },
                                    color = Color(0xFFFDE68A),
                                    fontSize = 12.sp
                                )
                            }

                            if (card.strongestAnswers.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Strongest Answers:", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                card.strongestAnswers.forEach { Text("✓ $it", color = Color(0xFFCBD5E1), fontSize = 12.sp) }
                            }

                            if (card.missedTalkingPoints.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Missed Talking Points:", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                card.missedTalkingPoints.forEach { Text("• $it", color = Color(0xFFCBD5E1), fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }

            if (state.suggestions.isNotEmpty()) {
                item {
                    Text("AI Suggestions Shown (${state.suggestions.size})", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                items(state.suggestions, key = { it.id }) { sug ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF0A0A0A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${sug.category.name} • ${sug.latencyMs}ms", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("Q: ${sug.questionText}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            RichAnswerBody(
                                text = sug.fullAnswer,
                                fontSizeSp = 13f,
                                showCodeCopyButton = false
                            )
                        }
                    }
                }
            }

            if (state.turns.isNotEmpty()) {
                item {
                    Text("Full Transcript (${state.turns.size} turns)", color = Color(0xFFA78BFA), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                items(state.turns, key = { it.id }) { turn ->
                    Text(
                        text = "[${turn.speaker.name}] ${turn.text}",
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreRingGauge(score: Int) {
    val sweep by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f) * 360f,
        animationSpec = tween(750),
        label = "scoreSweep"
    )
    val ringColor = when {
        score >= 80 -> Color(0xFF34D399)
        score >= 60 -> Color(0xFF38BDF8)
        else -> Color(0xFFF59E0B)
    }
    Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArc(
                color = Color(0xFF1E293B),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        Text(
            text = "$score",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
