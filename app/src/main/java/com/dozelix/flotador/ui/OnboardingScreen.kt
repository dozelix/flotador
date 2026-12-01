package com.dozelix.flotador.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dozelix.flotador.R
import com.dozelix.flotador.ui.theme.LocalStatusColors

@Composable
fun OnboardingScreen(
    initialDisplayName: String,
    isSaving: Boolean,
    errorMessage: String?,
    onCompleteOnboarding: (displayName: String, tankName: String) -> Unit,
    onSwitchAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultTank = stringResource(R.string.onboarding_default_tank_name)
    var displayName by rememberSaveable { mutableStateOf(initialDisplayName) }
    var tankName by rememberSaveable { mutableStateOf(defaultTank) }
    var localValidationError by rememberSaveable { mutableStateOf(false) }

    val statusColors = LocalStatusColors.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(14.dp)
                            .size(32.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.onboarding_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = {
                                displayName = it.take(50)
                                localValidationError = false
                            },
                            label = { Text(stringResource(R.string.onboarding_display_name_label)) },
                            placeholder = { Text(stringResource(R.string.onboarding_display_name_placeholder)) },
                            singleLine = true,
                            enabled = !isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_display_name_input")
                        )

                        OutlinedTextField(
                            value = tankName,
                            onValueChange = {
                                tankName = it.take(50)
                                localValidationError = false
                            },
                            label = { Text(stringResource(R.string.onboarding_tank_name_label)) },
                            placeholder = { Text(stringResource(R.string.onboarding_tank_name_placeholder)) },
                            singleLine = true,
                            enabled = !isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("onboarding_tank_name_input")
                        )

                        val visibleError = when {
                            localValidationError -> stringResource(R.string.onboarding_validation_error)
                            errorMessage != null -> errorMessage
                            else -> null
                        }

                        AnimatedVisibility(visible = visibleError != null) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = statusColors.secoContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = visibleError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColors.seco,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = {
                                val valid = displayName.trim().length in 2..50 &&
                                    tankName.trim().length in 2..50
                                if (!valid) {
                                    localValidationError = true
                                } else {
                                    onCompleteOnboarding(displayName.trim(), tankName.trim())
                                }
                            },
                            enabled = !isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("onboarding_save_button")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(text = stringResource(R.string.onboarding_btn_save))
                        }

                        TextButton(
                            onClick = onSwitchAccount,
                            enabled = !isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("onboarding_switch_account_button")
                        ) {
                            Text(text = stringResource(R.string.onboarding_btn_switch_account))
                        }
                    }
                }
            }
        }
    }
}
