use std::{
    net::{IpAddr, SocketAddr},
    path::PathBuf,
};
use tokio::{
    fs::{self, File},
    io::AsyncWriteExt,
};

const MAX_PLUGIN_BYTES: usize = 100 * 1024 * 1024; // 100 MB safety cap

fn host_from_url(url: &str) -> Result<String, String> {
    let without_query = url.split('?').next().unwrap_or(url);
    let without_fragment = without_query.split('#').next().unwrap_or(without_query);
    let without_scheme = without_fragment
        .split_once("://")
        .map(|(_, rest)| rest)
        .unwrap_or(without_fragment);

    let authority = without_scheme
        .split(['/', '?', '#'])
        .next()
        .unwrap_or("")
        .trim();

    if authority.is_empty() {
        return Err("URL is missing a host".to_string());
    }

    let host_port = authority
        .rsplit_once('@')
        .map(|(_, host)| host)
        .unwrap_or(authority)
        .trim();

    if host_port.is_empty() {
        return Err("URL host cannot be empty".to_string());
    }

    if let Some(rest) = host_port.strip_prefix('[') {
        let ipv6_str = rest
            .split_once(']')
            .map(|(ip, _)| ip)
            .ok_or_else(|| "Invalid IPv6 host in URL".to_string())?;
        let ip: IpAddr = ipv6_str
            .parse()
            .map_err(|_| "Invalid IPv6 address in URL".to_string())?;
        return Ok(ip.to_string());
    }

    if let Ok(sock_addr) = host_port.parse::<SocketAddr>() {
        return Ok(sock_addr.ip().to_string());
    }

    if let Ok(ip) = host_port.parse::<IpAddr>() {
        return Ok(ip.to_string());
    }

    let host = host_port.split(':').next().unwrap_or("").trim();
    if host.is_empty() {
        return Err("URL host cannot be empty".to_string());
    }

    Ok(host.to_ascii_lowercase())
}

fn filename_from_url(url: &str) -> Result<String, String> {
    let host = host_from_url(url)?;

    if let Ok(ip) = host.parse::<IpAddr>() {
        let safe_ip = match ip {
            IpAddr::V4(v4) => v4.to_string(),
            IpAddr::V6(v6) => v6.to_string().replace(':', "_"),
        };
        return Ok(format!("{safe_ip}.wasm"));
    }

    let cleaned: String = host
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-'))
        .collect();

    let domain = cleaned.trim_matches('.');
    if domain.is_empty() || !domain.contains('.') {
        return Err("URL must contain a valid domain name or IP address".to_string());
    }

    Ok(format!("{domain}.wasm"))
}

pub async fn download_plugin_to_dir(url: String) -> Result<PathBuf, String> {
    let runtime = crate::Utils::tokio_runtime().map_err(|error| error.to_string())?;

    runtime
        .spawn(async move {
            let trimmed_url = url.trim();
            if !(trimmed_url.starts_with("https://") || trimmed_url.starts_with("http://")) {
                return Err("URL must start with http:// or https://".to_string());
            }

            let plugins_dir = PathBuf::from(crate::Utils::extesions_dir());

            fs::create_dir_all(&plugins_dir)
                .await
                .map_err(|e| format!("Failed to create plugins directory: {e}"))?;

            let roots = webpki_root_certs::TLS_SERVER_ROOT_CERTS
                .iter()
                .filter_map(|c| reqwest::Certificate::from_der(c.as_ref()).ok());

            let client = reqwest::Client::builder()
                .tls_certs_only(roots)
                .connect_timeout(std::time::Duration::from_secs(10))
                .read_timeout(std::time::Duration::from_secs(30))
                .build()
                .map_err(|e| e.to_string())?;

            let response = client
                .get(trimmed_url)
                .send()
                .await
                .map_err(|e| format!("Download request failed: {e}"))?
                .error_for_status()
                .map_err(|e| format!("HTTP error downloading plugin: {e}"))?;

            if let Some(len) = response.content_length() {
                if len > MAX_PLUGIN_BYTES as u64 {
                    return Err(format!(
                        "Plugin exceeds maximum allowed size ({len} > {MAX_PLUGIN_BYTES} bytes)"
                    ));
                }
            }

            let final_name = filename_from_url(trimmed_url)?;

            let dest_path = plugins_dir.join(&final_name);
            let tmp_path = plugins_dir.join(format!(".{final_name}.tmp"));

            let mut stream = response;
            let mut buf = Vec::new();

            while let Some(chunk) = stream
                .chunk()
                .await
                .map_err(|e| format!("Failed reading downloaded chunk: {e}"))?
            {
                if buf.len() + chunk.len() > MAX_PLUGIN_BYTES {
                    return Err("Downloaded plugin exceeded maximum allowed size".to_string());
                }
                buf.extend_from_slice(&chunk);
            }

            // Ensure the downloaded bytes are a valid Wasm component before keeping the file
            let engine = wasmtime::Engine::default();
            if let Err(e) = wasmtime::component::Component::from_binary(&engine, &buf) {
                let _ = fs::remove_file(&tmp_path).await;
                return Err(format!(
                    "Downloaded file is not a valid Wasm component: {e}"
                ));
            }

            {
                let mut tmp_file = File::create(&tmp_path)
                    .await
                    .map_err(|e| format!("Failed creating temporary plugin file: {e}"))?;
                tmp_file
                    .write_all(&buf)
                    .await
                    .map_err(|e| format!("Failed writing temporary plugin file: {e}"))?;
                tmp_file
                    .sync_all()
                    .await
                    .map_err(|e| format!("Failed flushing temporary plugin file: {e}"))?;
            }

            fs::rename(&tmp_path, &dest_path).await.map_err(|e| {
                let _ = std::fs::remove_file(&tmp_path);
                format!("Failed moving plugin into place: {e}")
            })?;

            Ok(dest_path)
        })
        .await
        .map_err(|error| error.to_string())?
}
