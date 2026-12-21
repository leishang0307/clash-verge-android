//! Android has no app-writable system proxy: traffic is captured by a `VpnService` instead.
//!
//! Reads report "no proxy configured" and writes succeed without doing anything, so the shared
//! sysproxy flow (guard monitor, apply/reset) stays inert instead of failing on every call.

use crate::{Autoproxy, Result, Sysproxy};

impl Sysproxy {
    pub fn get_system_proxy() -> Result<Sysproxy> {
        Ok(Sysproxy::default())
    }

    pub fn set_system_proxy(&self) -> Result<()> {
        Ok(())
    }
}

impl Autoproxy {
    pub fn get_auto_proxy() -> Result<Autoproxy> {
        Ok(Autoproxy::default())
    }

    pub fn set_auto_proxy(&self) -> Result<()> {
        Ok(())
    }
}
