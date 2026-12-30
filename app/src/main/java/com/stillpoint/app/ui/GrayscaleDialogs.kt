package com.stillpoint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.stillpoint.app.core.FREE_PAUSES
import com.stillpoint.app.core.FREE_PAUSE_MINUTES
import com.stillpoint.app.core.MAX_PAUSE_MINUTES
import com.stillpoint.app.core.MIN_PAUSE_MINUTES
import com.stillpoint.app.core.PuzzleRun
import com.stillpoint.app.core.Puzzles
import com.stillpoint.app.core.formatMinutes

private val PausePresets = listOf(5, 10, 15, 30)
private const val MAX_ANSWER_DIGITS = 6
private const val MAX_PAUSE_DIGITS = 3

private fun digits(text: String, max: Int) = text.filter { it in '0'..'9' }.take(max)

/** Stands in the way of switching a protection off. A wrong answer starts over with a new puzzle. */
@Composable
fun PuzzleDialog(
    title: String,
    keepLabel: String,
    onSolved: () -> Unit,
    onDismiss: () -> Unit,
    puzzles: Int = 1,
) {
    var run by remember { mutableStateOf(PuzzleRun(puzzles)) }
    var answer by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }


    fun submit() {
        if (answer.isEmpty()) return
        val correct = Puzzles.isCorrect(run.current, answer)
        run = run.answer(answer)
        answer = ""
        message = when {
            correct -> null
            puzzles > 1 -> "That's not right. Back to puzzle 1 of $puzzles."
            else -> "That's not right. Here's a new puzzle."
        }
        if (run.isFinished) onSolved()
    }

    // Leaving for a calculator or a chatbot means a different puzzle on the way back.
    fun left() {
        run = run.restarted()
        answer = ""
        message = if (puzzles > 1) "You left, so it's back to puzzle 1." else "You left, so here's a new puzzle."
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { left() }

    Popup(onDismiss) {
        // One in a floating window doesn't stop this page, but using it takes the focus away.
        val focused = LocalWindowInfo.current.isWindowFocused
        var wasFocused by remember { mutableStateOf(false) }
        LaunchedEffect(focused) {
            if (wasFocused && !focused) left()
            wasFocused = focused
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        Muted(
            if (puzzles > 1) {
                "Solve $puzzles puzzles in a row first. Paper is fine."
            } else {
                "Solve this puzzle first. Paper is fine."
            },
            Modifier.padding(top = 4.dp),
        )
        if (puzzles > 1) {
            StepBar(
                done = run.solved.size,
                total = puzzles,
                label = "Puzzle ${run.solved.size + 1} of $puzzles",
                modifier = Modifier.padding(top = 20.dp),
            )
        }
        Muted(run.current.instruction, Modifier.padding(top = 20.dp))
        Text(
            run.current.question,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        LineField(
            answer,
            {
                answer = digits(it, MAX_ANSWER_DIGITS)
                message = null
            },
            "Your answer",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        InkButton(
            "Check answer",
            onClick = ::submit,
            modifier = Modifier.padding(top = 20.dp),
            enabled = answer.isNotEmpty(),
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction(keepLabel, onDismiss)
        }
    }
}

/** Asks whether an app should get its colours back for a while, or for good. */
@Composable
fun PauseDialog(
    appLabel: String,
    pausesToday: Int,
    onPause: (minutes: Int) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(PausePresets.first().toString()) }
    val minutes = text.toIntOrNull()?.takeIf { it in MIN_PAUSE_MINUTES..MAX_PAUSE_MINUTES }

    Popup(onDismiss) {
        Text("Show $appLabel in colour?", style = MaterialTheme.typography.titleMedium)
        Muted("For a while. Grayscale comes back by itself.", Modifier.padding(top = 4.dp, bottom = 16.dp))
        ChoiceRow(PausePresets, minutes, ::formatMinutes, onSelect = { text = it.toString() })
        LineField(
            text,
            { text = digits(it, MAX_PAUSE_DIGITS) },
            "Minutes",
            Modifier.padding(top = 8.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        )
        Muted(
            "Or type your own, $MIN_PAUSE_MINUTES to $MAX_PAUSE_MINUTES minutes.",
            Modifier.padding(top = 8.dp),
        )
        val left = (FREE_PAUSES - pausesToday).coerceAtLeast(0)
        Muted(
            when (left) {
                0 -> "You've paused it $pausesToday times today, so this takes a puzzle."
                else -> "$left more ${if (left == 1) "pause" else "pauses"} of up to $FREE_PAUSE_MINUTES minutes today. After that, or for longer, it takes a puzzle."
            },
            Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        InkButton(
            if (minutes == null) "Choose a time" else "Pause for ${formatMinutes(minutes)}",
            onClick = { minutes?.let(onPause) },
            enabled = minutes != null,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextAction("Cancel", onDismiss)
            TextAction("Turn off permanently", onRemove)
        }
    }
}
