//! Android VPN & in-process mihomo bridge.
//!
//! The mihomo core runs inside the app (see `gen/android/app/libs/libmihomo.aar`).
//! On Android, the app talks to mihomo over HTTP (`127.0.0.1:<port>` + `secret`).
//! When VPN mode is active, `ClashVpnService` owns the TUN interface and hands the
//! file descriptor to the core through the `tun.file-descriptor` key of the runtime config.

use anyhow::{Result, anyhow};

/// Unprivileged local DNS listener address for non-root Android.
/// Inside the VPN tunnel, `tun.dns-hijack: ["any:53"]` intercepts DNS traffic to 172.19.0.2:53
/// directly in the gVisor userspace stack without binding privileged port 53.
pub const DNS_LISTEN: &str = "127.0.0.1:1053";

#[cfg(target_os = "android")]
mod android {
    use std::sync::OnceLock;

    use anyhow::{Result, anyhow};
    use serde::Deserialize;
    use tauri::plugin::PluginHandle;

    const KOTLIN_PACKAGE: &str = "io.github.clash_verge_rev.clash_verge_rev";

    static HANDLE: OnceLock<PluginHandle<tauri::Wry>> = OnceLock::new();

    #[derive(Deserialize)]
    struct RunningResponse {
        running: bool,
    }

    /// Registers the Kotlin counterpart of this plugin.
    pub fn init() -> tauri::plugin::TauriPlugin<tauri::Wry> {
        tauri::plugin::Builder::new("clash-vpn")
            .setup(|_app, api| {
                let handle = api.register_android_plugin(KOTLIN_PACKAGE, "ClashVpnPlugin")?;
                let _ = HANDLE.set(handle);
                Ok(())
            })
            .build()
    }

    fn plugin_handle() -> Result<&'static PluginHandle<tauri::Wry>> {
        HANDLE
            .get()
            .ok_or_else(|| anyhow!("the VPN plugin is not registered yet"))
    }

    /// Asks the VpnService to take over the tunnel and run the core with `config_path`.
    pub fn start(config_path: &str) -> Result<()> {
        plugin_handle()?
            .run_mobile_plugin::<serde_json::Value>("start", serde_json::json!({ "configPath": config_path }))
            .map_err(|error| anyhow!("failed to start the VPN service: {error}"))?;
        Ok(())
    }

    /// Stops the VpnService and with it the TUN interface.
    pub fn stop() -> Result<()> {
        plugin_handle()?
            .run_mobile_plugin::<serde_json::Value>("stop", serde_json::json!({}))
            .map_err(|error| anyhow!("failed to stop the VPN service: {error}"))?;
        Ok(())
    }

    /// Starts the in-process mihomo core without a VPN tunnel (control plane + local proxy only).
    pub fn start_core(config_path: &str) -> Result<()> {
        plugin_handle()?
            .run_mobile_plugin::<serde_json::Value>("startCore", serde_json::json!({ "configPath": config_path }))
            .map_err(|error| anyhow!("failed to start the in-process mihomo core: {error}"))?;
        Ok(())
    }

    /// Stops the in-process mihomo core.
    pub fn stop_core() -> Result<()> {
        plugin_handle()?
            .run_mobile_plugin::<serde_json::Value>("stopCore", serde_json::json!({}))
            .map_err(|error| anyhow!("failed to stop the in-process mihomo core: {error}"))?;
        Ok(())
    }

    /// Returns whether `ClashVpnService` currently holds an active VPN tunnel.
    pub fn is_running() -> Result<bool> {
        let resp = plugin_handle()?
            .run_mobile_plugin::<RunningResponse>("isRunning", serde_json::json!({}))
            .map_err(|error| anyhow!("failed to query VPN status: {error}"))?;
        Ok(resp.running)
    }

    /// Copies bundled geo databases from APK assets into `dest_dir` when missing.
    pub fn extract_geo_assets(dest_dir: &str) -> Result<()> {
        plugin_handle()?
            .run_mobile_plugin::<serde_json::Value>("extractGeoAssets", serde_json::json!({ "destDir": dest_dir }))
            .map_err(|error| anyhow!("failed to extract geo assets: {error}"))?;
        Ok(())
    }
}

#[cfg(target_os = "android")]
pub use android::{extract_geo_assets, init, is_running, start, start_core, stop, stop_core};

#[cfg(not(target_os = "android"))]
pub fn init() -> tauri::plugin::TauriPlugin<tauri::Wry> {
    tauri::plugin::Builder::new("clash-vpn").build()
}

#[cfg(not(target_os = "android"))]
pub fn start(_config_path: &str) -> Result<()> {
    Err(anyhow!("the VPN service only exists on Android"))
}

#[cfg(not(target_os = "android"))]
pub fn stop() -> Result<()> {
    Err(anyhow!("the VPN service only exists on Android"))
}

#[cfg(not(target_os = "android"))]
#[allow(dead_code)]
pub fn start_core(_config_path: &str) -> Result<()> {
    Err(anyhow!("the in-process core only exists on Android"))
}

#[cfg(not(target_os = "android"))]
#[allow(dead_code)]
pub fn stop_core() -> Result<()> {
    Err(anyhow!("the in-process core only exists on Android"))
}

#[cfg(not(target_os = "android"))]
pub fn is_running() -> Result<bool> {
    Ok(false)
}

#[cfg(not(target_os = "android"))]
#[allow(dead_code)]
pub fn extract_geo_assets(_dest_dir: &str) -> Result<()> {
    Ok(())
}

/// Syncs `tauri-plugin-mihomo` to the HTTP controller endpoint defined in `Config::clash()`.
#[cfg(target_os = "android")]
pub async fn sync_mihomo_http_client() -> Result<(String, Option<String>)> {
    use std::net::SocketAddr;
    use std::str::FromStr as _;

    let info = crate::config::Config::clash().await.latest_arc().get_client_info();
    let addr = SocketAddr::from_str(&info.server)
        .unwrap_or_else(|_| SocketAddr::from(([127, 0, 0, 1], 9097)));
    let host = addr.ip().to_string();
    let port = addr.port();

    let mihomo = crate::core::handle::Handle::mihomo();
    mihomo.update_protocol(tauri_plugin_mihomo::models::Protocol::Http)?;
    mihomo.update_external_host(Some(&host));
    mihomo.update_external_port(Some(port));
    mihomo.update_secret(info.secret.as_deref());

    Ok((format!("{host}:{port}"), info.secret))
}

fn ensure_controller_fields(mapping: &mut serde_yaml_ng::Mapping, controller: &str, secret: Option<&str>) {
    use serde_yaml_ng::Value;

    mapping.insert("external-controller".into(), Value::String(controller.into()));
    mapping.remove("external-controller-unix");
    if let Some(secret) = secret {
        mapping.insert("secret".into(), Value::String(secret.into()));
    }
}

fn sanitize_android_dns_listen(dns: &mut serde_yaml_ng::Mapping) {
    use serde_yaml_ng::Value;

    let needs_override = match dns.get("listen").and_then(Value::as_str) {
        None => true,
        Some(listen) => listen
            .rsplit(':')
            .next()
            .and_then(|p| p.parse::<u16>().ok())
            .is_none_or(|port| port < 1024),
    };
    if needs_override {
        dns.insert("listen".into(), Value::String(DNS_LISTEN.into()));
    }
}

/// Adds the Android VPN tunnel section and ensures DNS + HTTP external-controller are configured.
///
/// The file descriptor is unknown here — `ClashVpnService` owns the interface — so it is left as
/// `file-descriptor: 0` for the Kotlin side to replace with the real detached fd.
pub fn with_tunnel_section(yaml: &str, controller: &str, secret: Option<&str>) -> Result<String> {
    use serde_yaml_ng::{Mapping, Value};

    let mut config: Value = serde_yaml_ng::from_str(yaml)?;
    let mapping = config
        .as_mapping_mut()
        .ok_or_else(|| anyhow!("the runtime config is not a mapping"))?;

    ensure_controller_fields(mapping, controller, secret);

    let mut tun = Mapping::new();
    tun.insert("enable".into(), Value::Bool(true));
    tun.insert("stack".into(), Value::String("gvisor".into()));
    // Android 14+ restricts netlink route/interface monitoring for non-root apps;
    // Android VpnService owns routing and interface binding.
    tun.insert("auto-route".into(), Value::Bool(false));
    tun.insert("auto-detect-interface".into(), Value::Bool(false));
    tun.insert("strict-route".into(), Value::Bool(false));
    tun.insert("mtu".into(), Value::Number(9000.into()));
    tun.insert(
        "inet4-address".into(),
        Value::Sequence(vec![Value::String("172.19.0.1/30".into())]),
    );
    tun.insert("dns-hijack".into(), Value::Sequence(vec![Value::String("any:53".into())]));
    tun.insert("file-descriptor".into(), Value::Number(0.into()));
    mapping.insert("tun".into(), Value::Mapping(tun));

    let dns = mapping
        .entry(Value::String("dns".into()))
        .or_insert_with(|| Value::Mapping(Mapping::new()));
    if !dns.is_mapping() {
        *dns = Value::Mapping(Mapping::new());
    }
    if let Some(dns_map) = dns.as_mapping_mut() {
        dns_map.insert("enable".into(), Value::Bool(true));
        sanitize_android_dns_listen(dns_map);
        if !dns_map.contains_key("enhanced-mode") {
            dns_map.insert("enhanced-mode".into(), Value::String("fake-ip".into()));
        }
        if !dns_map.contains_key("fake-ip-range") {
            dns_map.insert("fake-ip-range".into(), Value::String("198.18.0.1/16".into()));
        }
        let has_nameservers = dns_map
            .get("nameserver")
            .and_then(Value::as_sequence)
            .is_some_and(|seq| !seq.is_empty());
        if !has_nameservers {
            dns_map.insert(
                "nameserver".into(),
                Value::Sequence(vec![
                    Value::String("223.5.5.5".into()),
                    Value::String("119.29.29.29".into()),
                    Value::String("8.8.8.8".into()),
                ]),
            );
        }
        let has_default_ns = dns_map
            .get("default-nameserver")
            .and_then(Value::as_sequence)
            .is_some_and(|seq| !seq.is_empty());
        if !has_default_ns {
            dns_map.insert(
                "default-nameserver".into(),
                Value::Sequence(vec![
                    Value::String("223.5.5.5".into()),
                    Value::String("119.29.29.29".into()),
                    Value::String("8.8.8.8".into()),
                ]),
            );
        }
    }

    Ok(serde_yaml_ng::to_string(&config)?)
}

/// Prepares the runtime YAML for Android in-process execution without a VPN tunnel.
#[cfg(target_os = "android")]
pub fn without_tunnel_section(yaml: &str, controller: &str, secret: Option<&str>) -> Result<String> {
    use serde_yaml_ng::{Mapping, Value};

    let mut config: Value = serde_yaml_ng::from_str(yaml)?;
    let mapping = config
        .as_mapping_mut()
        .ok_or_else(|| anyhow!("the runtime config is not a mapping"))?;

    ensure_controller_fields(mapping, controller, secret);

    let mut tun = Mapping::new();
    tun.insert("enable".into(), Value::Bool(false));
    mapping.insert("tun".into(), Value::Mapping(tun));

    if let Some(Value::Mapping(dns_map)) = mapping.get_mut("dns") {
        sanitize_android_dns_listen(dns_map);
    }

    Ok(serde_yaml_ng::to_string(&config)?)
}
