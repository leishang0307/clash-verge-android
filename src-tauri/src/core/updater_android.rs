//! Android 没有应用内更新：`tauri-plugin-updater` 只在桌面存在，APK 走应用商店或重新安装。
//! 这里保留与桌面版相同的入口，更新命令直接报错，后台检查什么都不做。

use crate::singleton;
use anyhow::Result;
use serde::Serialize;

pub struct SilentUpdater;

singleton!(SilentUpdater, SILENT_UPDATER);

#[derive(Serialize, specta::Type)]
#[serde(rename_all = "snake_case")]
pub enum InstallUpdateOutcome {
    Installed,
    Cancelled,
    UpdateChanged,
}

/// 与桌面版的 wire shape 保持一致，前端类型不用改。
#[derive(Clone, Serialize, specta::Type)]
#[serde(tag = "event", content = "data")]
pub enum DownloadEvent {
    #[serde(rename_all = "camelCase")]
    Started {
        content_length: Option<u64>,
    },
    #[serde(rename_all = "camelCase")]
    Progress {
        chunk_length: usize,
    },
    Finished,
    Installing,
}

pub fn is_build_to_stable(current: &str, remote: &str) -> bool {
    let Some((base, build)) = current.trim_start_matches('v').split_once('+') else {
        return false;
    };
    !build.is_empty() && !base.contains('-') && base == remote.trim_start_matches('v')
}

impl SilentUpdater {
    const fn new() -> Self {
        Self
    }

    pub async fn install_update(
        &self,
        _app_handle: &tauri::AppHandle,
        _version: &str,
        _on_event: impl Fn(DownloadEvent) + Sync,
    ) -> Result<InstallUpdateOutcome> {
        anyhow::bail!("应用内更新在 Android 上不可用")
    }

    pub fn cancel_download(&self) {}

    pub async fn discard_pending(&self) {}

    pub async fn start_background_check(&self, _app_handle: tauri::AppHandle) {}
}
