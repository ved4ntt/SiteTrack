package app.sitetrack.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.sitetrack.R

@Composable
fun msgText(msg: Msg): String = when (msg) {
    is Msg.Res -> stringResource(msg.id, *msg.args.toTypedArray())
    is Msg.Plain -> msg.text
}

@Composable
fun roleLabel(role: String): String = stringResource(
    when (role) {
        "owner" -> R.string.role_owner
        "admin" -> R.string.role_admin
        "manager" -> R.string.role_manager
        "supervisor" -> R.string.role_supervisor
        else -> R.string.role_accountant
    },
)
