package com.theblankstate.preamble.ui.account

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.theblankstate.preamble.R
import com.theblankstate.preamble.ui.legal.PolicyLinks
import com.theblankstate.preamble.ui.safety.BlockedPeopleSheet
import com.theblankstate.preamble.ui.screens.SettingsGroupSection
import com.theblankstate.preamble.ui.screens.SettingsItemRow

/**
 * Settings > Account & Cloud Sync > Privacy & safety: the blocked-people list
 * and account deletion. Signed out, deletion points to the web request form.
 */
@Composable
fun AccountPrivacySection(signedIn: Boolean, scaleFactor: Float = 1f) {
    val context = LocalContext.current
    var showBlockedPeople by remember { mutableStateOf(false) }
    var showDeleteAccount by remember { mutableStateOf(false) }

    val chevron: @Composable () -> Unit = {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    SettingsGroupSection(
        title = stringResource(R.string.compliance_section_privacy_safety),
        scaleFactor = scaleFactor
    ) {
        if (signedIn) {
            SettingsItemRow(
                title = stringResource(R.string.compliance_blocked_people_title),
                subtitle = stringResource(R.string.compliance_blocked_people_subtitle),
                icon = Icons.Default.Block,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                iconBgColor = MaterialTheme.colorScheme.surfaceVariant,
                scaleFactor = scaleFactor,
                onClick = { showBlockedPeople = true },
                trailingContent = chevron
            )
            SettingsItemRow(
                title = stringResource(R.string.compliance_delete_account_title),
                subtitle = stringResource(R.string.compliance_delete_account_subtitle),
                icon = Icons.Default.DeleteForever,
                iconTint = MaterialTheme.colorScheme.error,
                iconBgColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                scaleFactor = scaleFactor,
                onClick = { showDeleteAccount = true },
                trailingContent = chevron
            )
        } else {
            SettingsItemRow(
                title = stringResource(R.string.compliance_delete_account_title),
                subtitle = stringResource(R.string.compliance_delete_account_signed_out_subtitle),
                icon = Icons.Default.DeleteForever,
                iconTint = MaterialTheme.colorScheme.error,
                iconBgColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                scaleFactor = scaleFactor,
                onClick = { PolicyLinks.open(context, PolicyLinks.DELETE_ACCOUNT_URL) },
                trailingContent = chevron
            )
        }
    }

    if (showBlockedPeople) BlockedPeopleSheet(onDismiss = { showBlockedPeople = false })
    if (showDeleteAccount) DeleteAccountSheet(onDismiss = { showDeleteAccount = false })
}
