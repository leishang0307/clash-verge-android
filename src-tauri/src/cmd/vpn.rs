use super::CmdResult;
use crate::{cmd::StringifyErr as _, core::vpn};

/// Starts the Android VPN tunnel and routes traffic through the in-process mihomo core.
#[tauri::command]
#[specta::specta]
pub async fn start_vpn() -> CmdResult<()> {
    #[cfg(target_os = "android")]
    {
        crate::core::CoreManager::global()
            .start_android_vpn()
            .await
            .stringify_err()?;
        Ok(())
    }
    #[cfg(not(target_os = "android"))]
    {
        vpn::start("").stringify_err()?;
        Ok(())
    }
}

/// Stops the Android VPN tunnel and returns the in-process core to non-TUN mode.
#[tauri::command]
#[specta::specta]
pub async fn stop_vpn() -> CmdResult<()> {
    #[cfg(target_os = "android")]
    {
        crate::core::CoreManager::global()
            .stop_android_vpn()
            .await
            .stringify_err()?;
        Ok(())
    }
    #[cfg(not(target_os = "android"))]
    {
        vpn::stop().stringify_err()?;
        Ok(())
    }
}

/// Returns whether the Android VpnService tunnel is currently active.
#[tauri::command]
#[specta::specta]
pub async fn get_vpn_status() -> CmdResult<bool> {
    tokio::task::spawn_blocking(vpn::is_running)
        .await
        .map_err(|err| format!("failed to join VPN status check: {err}"))?
        .stringify_err()
}
