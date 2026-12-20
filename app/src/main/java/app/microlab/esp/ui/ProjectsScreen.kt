package app.microlab.esp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.microlab.esp.R
import app.microlab.esp.data.Project

@Composable
fun ProjectsScreen(
    projects: List<Project>,
    boards: Map<String, BoardUi>,
    onCreateProject: (name: String, description: String, templateId: String) -> String,
    onOpenProject: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showNewProject by remember { mutableStateOf(false) }
    var projectToDelete by remember { mutableStateOf<Project?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Projetos", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "Um código, uma ou várias placas",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Button(
                    onClick = { showNewProject = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Novo")
                }
            }
        }

        if (projects.isEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                EmptyState(
                    iconRes = R.drawable.ic_code,
                    title = "Crie seu primeiro projeto",
                    text = "Escolha um modelo pronto (pisca LED, ADC, I2C ou multi-placa), edite o código no celular e envie para suas ESP32-C3.",
                    actionLabel = "Novo projeto",
                    onAction = { showNewProject = true },
                )
            }
            item {
                InfoNote(
                    title = "Vários projetos, várias placas",
                    text = "Cada projeto guarda seus próprios arquivos e pode ser enviado para quantas placas você quiser. Ao usar duas ou mais placas, cada uma recebe um device_config.py com ALIAS e ROLE diferentes.",
                )
            }
        } else {
            items(projects.size) { index ->
                val project = projects[index]
                ProjectCard(
                    project = project,
                    boards = boards,
                    onClick = { onOpenProject(project.id) },
                    onDuplicate = { onDuplicate(project.id) },
                    onDelete = { projectToDelete = project },
                )
            }
            item {
                Spacer(Modifier.height(2.dp))
                InfoNote(
                    title = "Dica multi-placa",
                    text = "Associe duas ou mais placas na aba Placas do projeto e use Enviar e reiniciar. Cada placa recebe o mesmo código com ALIAS e ROLE próprios no device_config.py.",
                )
            }
        }
    }

    if (showNewProject) {
        NewProjectDialog(
            onDismiss = { showNewProject = false },
            onCreate = { name, description, templateId ->
                showNewProject = false
                val id = onCreateProject(name, description, templateId)
                onOpenProject(id)
            },
        )
    }

    projectToDelete?.let { project ->
        ConfirmDialog(
            title = "Excluir projeto?",
            text = "O projeto '${project.name}' e seus arquivos serão apagados do celular. Os arquivos já enviados às placas não são removidos.",
            confirmLabel = "Excluir",
            destructive = true,
            onDismiss = { projectToDelete = null },
            onConfirm = {
                projectToDelete = null
                onDelete(project.id)
            },
        )
    }
}
