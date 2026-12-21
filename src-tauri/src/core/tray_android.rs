//! Android 没有系统托盘：Tauri 的 `tray` / `menu` 模块只在桌面存在。
//! 这里保留与桌面版相同的入口，全部为空操作，调用方不必按平台分支。

use crate::{config::IVerge, singleton};
use anyhow::Result;

pub const TRAY_ID: &str = "clash-verge-rev-tray";

pub struct Tray;

singleton!(Tray, TRAY);

impl Tray {
    const fn new() -> Self {
        Self
    }

    pub async fn init(&self) -> Result<()> {
        Ok(())
    }

    pub async fn update_click_behavior(&self) -> Result<()> {
        Ok(())
    }

    pub async fn update_menu(&self) -> Result<()> {
        Ok(())
    }

    pub async fn update_icon(&self, _verge: &IVerge) -> Result<()> {
        Ok(())
    }

    pub async fn update_tooltip(&self) -> Result<()> {
        Ok(())
    }

    pub async fn update_part(&self) -> Result<()> {
        Ok(())
    }

    pub async fn update_menu_and_icon(&self) {}
}
