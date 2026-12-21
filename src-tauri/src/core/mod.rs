pub mod auto_backup;
pub mod autostart;
pub mod backup;
#[cfg(not(target_os = "android"))]
pub mod hotkey;
#[cfg(target_os = "android")]
#[path = "hotkey_android.rs"]
pub mod hotkey;
pub mod lightweight;
pub mod listener;
pub mod logger;
pub mod manager;
#[cfg(target_os = "macos")]
pub mod network_watch;
pub mod notify;
pub(crate) mod owner_identity;
pub mod proxy_control;
pub mod runstate;
pub mod service;
pub mod sysopt;
pub mod timer;
#[cfg(not(target_os = "android"))]
pub mod tray;
#[cfg(target_os = "android")]
#[path = "tray_android.rs"]
pub mod tray;
#[cfg(not(target_os = "android"))]
pub mod updater;
#[cfg(target_os = "android")]
#[path = "updater_android.rs"]
pub mod updater;
pub mod validate;
pub mod vpn;
pub mod win_uwp;

pub use self::{manager::CoreManager, timer::Timer, updater::SilentUpdater};
pub use notify::{handle, notification};
