//! Android 没有全局快捷键：`tauri-plugin-global-shortcut` 只在桌面存在。
//! 这里保留与桌面版相同的入口，全部为空操作，调用方不必按平台分支。

use crate::singleton;
use anyhow::Result;
use tristr::alias::String;

pub struct Hotkey;

singleton!(Hotkey, INSTANCE);

impl Hotkey {
    const fn new() -> Self {
        Self
    }

    pub async fn init(&self, _skip: bool) -> Result<()> {
        Ok(())
    }

    pub fn reset(&self) -> Result<()> {
        Ok(())
    }

    pub async fn update(&self, _new_hotkeys: Vec<String>) -> Result<()> {
        Ok(())
    }
}
