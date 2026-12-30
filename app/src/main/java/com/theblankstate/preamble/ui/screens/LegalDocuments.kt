package com.theblankstate.preamble.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.theblankstate.preamble.R

data class LegalSection(
    val heading: String,
    val body: String = "",
    val bullets: List<String> = emptyList(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentSheet(
    title: String,
    sections: List<LegalSection>,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            sections.forEach { section ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        section.heading,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (section.body.isNotEmpty()) {
                        Text(
                            section.body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    section.bullets.forEach { bullet ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 4.dp),
                        ) {
                            Text("•", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            Text(bullet, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** One section read from string resources: a heading, an optional body and its bullets. */
@Composable
private fun legalSection(
    @StringRes heading: Int,
    @StringRes body: Int? = null,
    vararg bullets: Int,
): LegalSection = LegalSection(
    heading = stringResource(heading),
    body = body?.let { stringResource(it) }.orEmpty(),
    bullets = bullets.map { stringResource(it) },
)

/** The contact lines; the address and the website are the same in every language. */
@Composable
private fun contactBullets(): List<String> = listOf(
    stringResource(R.string.legal_contact_email_line, stringResource(R.string.legal_contact_email_value)),
    stringResource(R.string.legal_contact_website_line, stringResource(R.string.legal_contact_website_value)),
)

@Composable
fun privacyPolicySections(): List<LegalSection> = listOf(
    legalSection(
        R.string.legal_privacy_s1_heading,
        R.string.legal_privacy_s1_body,
        R.string.legal_privacy_s1_b1,
        R.string.legal_privacy_s1_b2,
        R.string.legal_privacy_s1_b3,
        R.string.legal_privacy_s1_b4,
        R.string.legal_privacy_s1_b5,
        R.string.legal_privacy_s1_b6,
    ),
    legalSection(
        R.string.legal_privacy_s2_heading,
        R.string.legal_privacy_s2_body,
        R.string.legal_privacy_s2_b1,
        R.string.legal_privacy_s2_b2,
        R.string.legal_privacy_s2_b3,
        R.string.legal_privacy_s2_b4,
        R.string.legal_privacy_s2_b5,
    ),
    legalSection(
        R.string.legal_privacy_s3_heading,
        R.string.legal_privacy_s3_body,
        R.string.legal_privacy_s3_b1,
        R.string.legal_privacy_s3_b2,
        R.string.legal_privacy_s3_b3,
        R.string.legal_privacy_s3_b4,
        R.string.legal_privacy_s3_b5,
        R.string.legal_privacy_s3_b6,
    ),
    legalSection(
        R.string.legal_privacy_s4_heading,
        R.string.legal_privacy_s4_body,
        R.string.legal_privacy_s4_b1,
        R.string.legal_privacy_s4_b2,
        R.string.legal_privacy_s4_b3,
    ),
    legalSection(
        R.string.legal_privacy_s5_heading,
        R.string.legal_privacy_s5_body,
        R.string.legal_privacy_s5_b1,
        R.string.legal_privacy_s5_b2,
        R.string.legal_privacy_s5_b3,
        R.string.legal_privacy_s5_b4,
    ),
    legalSection(
        R.string.legal_privacy_s6_heading,
        R.string.legal_privacy_s6_body,
        R.string.legal_privacy_s6_b1,
        R.string.legal_privacy_s6_b2,
        R.string.legal_privacy_s6_b3,
        R.string.legal_privacy_s6_b4,
        R.string.legal_privacy_s6_b5,
    ),
    legalSection(
        R.string.legal_privacy_s7_heading,
        R.string.legal_privacy_s7_body,
        R.string.legal_privacy_s7_b1,
        R.string.legal_privacy_s7_b2,
        R.string.legal_privacy_s7_b3,
        R.string.legal_privacy_s7_b4,
        R.string.legal_privacy_s7_b5,
        R.string.legal_privacy_s7_b6,
    ),
    LegalSection(
        heading = stringResource(R.string.legal_contact_heading),
        body = stringResource(R.string.legal_privacy_s8_body),
        bullets = contactBullets(),
    ),
)

@Composable
fun termsAndConditionsSections(): List<LegalSection> = listOf(
    legalSection(
        R.string.legal_terms_s1_heading,
        R.string.legal_terms_s1_body,
        R.string.legal_terms_s1_b1,
        R.string.legal_terms_s1_b2,
        R.string.legal_terms_s1_b3,
        R.string.legal_terms_s1_b4,
        R.string.legal_terms_s1_b5,
    ),
    legalSection(
        R.string.legal_terms_s2_heading,
        R.string.legal_terms_s2_body,
        R.string.legal_terms_s2_b1,
        R.string.legal_terms_s2_b2,
        R.string.legal_terms_s2_b3,
        R.string.legal_terms_s2_b4,
        R.string.legal_terms_s2_b5,
        R.string.legal_terms_s2_b6,
    ),
    legalSection(
        R.string.legal_terms_s3_heading,
        R.string.legal_terms_s3_body,
        R.string.legal_terms_s3_b1,
        R.string.legal_terms_s3_b2,
        R.string.legal_terms_s3_b3,
        R.string.legal_terms_s3_b4,
    ),
    legalSection(
        R.string.legal_terms_s4_heading,
        R.string.legal_terms_s4_body,
        R.string.legal_terms_s4_b1,
        R.string.legal_terms_s4_b2,
        R.string.legal_terms_s4_b3,
        R.string.legal_terms_s4_b4,
        R.string.legal_terms_s4_b5,
    ),
    legalSection(
        R.string.legal_terms_s5_heading,
        R.string.legal_terms_s5_body,
        R.string.legal_terms_s5_b1,
        R.string.legal_terms_s5_b2,
        R.string.legal_terms_s5_b3,
        R.string.legal_terms_s5_b4,
    ),
    legalSection(
        R.string.legal_terms_s6_heading,
        R.string.legal_terms_s6_body,
        R.string.legal_terms_s6_b1,
        R.string.legal_terms_s6_b2,
        R.string.legal_terms_s6_b3,
        R.string.legal_terms_s6_b4,
        R.string.legal_terms_s6_b5,
        R.string.legal_terms_s6_b6,
    ),
    legalSection(
        R.string.legal_terms_s7_heading,
        R.string.legal_terms_s7_body,
        R.string.legal_terms_s7_b1,
        R.string.legal_terms_s7_b2,
        R.string.legal_terms_s7_b3,
        R.string.legal_terms_s7_b4,
        R.string.legal_terms_s7_b5,
        R.string.legal_terms_s7_b6,
    ),
    legalSection(
        R.string.legal_terms_s8_heading,
        R.string.legal_terms_s8_body,
        R.string.legal_terms_s8_b1,
        R.string.legal_terms_s8_b2,
        R.string.legal_terms_s8_b3,
        R.string.legal_terms_s8_b4,
        R.string.legal_terms_s8_b5,
    ),
    legalSection(
        R.string.legal_terms_s9_heading,
        R.string.legal_terms_s9_body,
    ),
    LegalSection(
        heading = stringResource(R.string.legal_contact_heading),
        body = stringResource(R.string.legal_terms_s10_body),
        bullets = contactBullets(),
    ),
)
