package app.signalo.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.AppContainer
import app.signalo.R
import app.signalo.locator.LocatorTarget
import app.signalo.locator.SourceKind
import app.signalo.model.CellTower
import app.signalo.scan.OperatorInfo
import app.signalo.scan.ScanProblem
import app.signalo.ui.Good
import app.signalo.ui.InfoRow
import app.signalo.ui.KeepScanning
import app.signalo.ui.MessageCard
import app.signalo.ui.ProblemCard
import app.signalo.ui.ScreenHeader
import app.signalo.ui.SignalBar
import app.signalo.ui.Sparkline
import app.signalo.ui.Tag
import app.signalo.ui.signalColor
import app.signalo.util.RadioMath

fun CellTower.toTarget() = LocatorTarget(key, SourceKind.CELL, title, operator ?: tech)

@Composable
fun CellScreen(container: AppContainer, enabled: Boolean, onLocate: (LocatorTarget) -> Unit) {
    val scanner = container.cell
    KeepScanning(scanner, enabled)
    val cells by scanner.cells.collectAsStateWithLifecycle()
    val op by scanner.operator.collectAsStateWithLifecycle()
    val problem by scanner.problem.collectAsStateWithLifecycle()
    CellContent(cells, op, if (enabled) problem else null, onLocate)
}

@Composable
fun CellContent(cells: List<CellTower>, op: OperatorInfo?, problem: ScanProblem?, onLocate: (LocatorTarget) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            ScreenHeader(
                stringResource(R.string.tab_cell),
                listOfNotNull(op?.network, op?.country, stringResource(R.string.cell_summary, cells.size)).joinToString(" · "),
            )
        }
        problem?.let { item { ProblemCard(it) } }
        item { MessageCard(stringResource(R.string.cell_hint)) }
        items(cells) { c -> CellCard(c) { onLocate(c.toTarget()) } }
        if (cells.isEmpty()) item { Text(stringResource(R.string.cell_none), modifier = Modifier.padding(8.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CellCard(c: CellTower, onLocate: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleMedium)
                    c.operator?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                }
                c.dbm?.let { Text("$it dBm", style = MaterialTheme.typography.titleMedium, color = signalColor(it + 20.0)) }
            }
            Spacer(Modifier.height(6.dp))
            c.dbm?.let { SignalBar(it + 20.0) }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(c.tech, cs.primary)
                Tag(stringResource(if (c.registered) R.string.cell_serving else R.string.cell_neighbour), if (c.registered) Good else cs.outline)
                Tag(stringResource(R.string.cell_level, c.level), cs.secondary)
                c.distanceM?.let { Tag("≈ " + RadioMath.formatDistance(it), cs.tertiary) }
            }
            SelectionContainer { Column(Modifier.padding(top = 6.dp)) { c.fields.forEach { (k, v) -> InfoRow(k, v) } } }
            if (c.history.size > 1) Sparkline(c.history, minV = -130f, maxV = -50f)
            TextButton(onClick = onLocate) {
                Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_locate))
            }
        }
    }
}
