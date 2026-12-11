use std::{
    collections::HashMap,
    sync::{Arc, Mutex, OnceLock, mpsc},
    thread,
};

use matrix_harness::{Agent, AgentEvent, ChatConfig, ChatSession, Model, ToolMode, Toolbox};

const THINK_OPEN: &str = "<think>";
const THINK_CLOSE: &str = "</think>";
const FN_TAG: &str = "<function name=\"";

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum FfiChatError {
    #[error("Chat error: {0}")]
    Chat(String),
}

#[uniffi::export(with_foreign)]
pub trait ChatListener: Send + Sync {
    fn on_greeting(&self, message: String);
    fn on_user(&self, text: String);
    fn on_tool_call(&self, name: String);
    fn on_tool_result(&self, name: String, result: String, failed: bool);
    fn on_assistant_chunk(&self, chunk: String);
    fn on_assistant_done(&self);
    fn on_error(&self, message: String);
}

enum ChatCommand {
    SendMessage {
        prompt: String,
        enable_thinking: bool,
        listener: Arc<dyn ChatListener>,
        reply_tx: mpsc::Sender<Result<(), String>>,
    },
    Close,
}

struct ChatSessionHandle {
    tx: mpsc::Sender<ChatCommand>,
}

static CHAT_SESSIONS: OnceLock<Mutex<HashMap<String, ChatSessionHandle>>> = OnceLock::new();

fn chat_sessions() -> &'static Mutex<HashMap<String, ChatSessionHandle>> {
    CHAT_SESSIONS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn partial_tag_suffix(s: &str, tag: &str) -> usize {
    (1..tag.len())
        .rev()
        .find(|&n| s.ends_with(&tag[..n]))
        .unwrap_or(0)
}

struct StreamEmitter<'a> {
    listener: &'a dyn ChatListener,
    in_reasoning: bool,
    open_checked: bool,
    suppress_fn: bool,
    emitted_any: bool,
    pending: String,
}

impl<'a> StreamEmitter<'a> {
    fn new(listener: &'a dyn ChatListener, think: bool) -> Self {
        Self {
            listener,
            in_reasoning: think,
            open_checked: false,
            suppress_fn: false,
            emitted_any: false,
            pending: String::new(),
        }
    }

    fn reset_round(&mut self, think: bool) {
        self.in_reasoning = think;
        self.open_checked = false;
        self.suppress_fn = false;
        self.pending.clear();
    }

    fn emit_text(&mut self, text: String) {
        if text.is_empty() {
            return;
        }
        self.emitted_any = true;
        self.listener.on_assistant_chunk(text);
    }

    fn push(&mut self, chunk: &str) {
        self.pending.push_str(chunk);
        loop {
            if self.in_reasoning {
                if !self.open_checked {
                    let t = self.pending.trim_start();
                    if t.is_empty() {
                        return;
                    }
                    if let Some(rest) = t.strip_prefix(THINK_OPEN) {
                        self.pending = rest.to_string();
                        self.open_checked = true;
                    } else if THINK_OPEN.starts_with(t) {
                        return;
                    } else {
                        self.open_checked = true;
                    }
                }

                if let Some(i) = self.pending.find(THINK_CLOSE) {
                    self.pending.replace_range(..i + THINK_CLOSE.len(), "");
                    self.in_reasoning = false;
                    continue;
                }

                let keep = partial_tag_suffix(&self.pending, THINK_CLOSE);
                let cut = self.pending.len() - keep;
                self.pending.drain(..cut);
                return;
            } else {
                if self.suppress_fn {
                    self.pending.clear();
                    return;
                }
                if let Some(i) = self.pending.find(FN_TAG) {
                    let before = self.pending[..i].to_string();
                    self.pending.clear();
                    self.suppress_fn = true;
                    self.emit_text(before);
                } else {
                    let keep = partial_tag_suffix(&self.pending, FN_TAG);
                    let cut = self.pending.len() - keep;
                    let out: String = self.pending.drain(..cut).collect();
                    self.emit_text(out);
                }
                return;
            }
        }
    }

    fn finish(&mut self) {
        if !self.in_reasoning && !self.suppress_fn && !self.pending.is_empty() {
            let rest = std::mem::take(&mut self.pending);
            self.emit_text(rest);
        }
        self.pending.clear();
    }
}

fn run_session_thread(
    extension_name: Option<String>,
    listener: Arc<dyn ChatListener>,
    cmd_rx: mpsc::Receiver<ChatCommand>,
    init_tx: mpsc::Sender<Result<(), String>>,
) {
    futures_lite::future::block_on(async move {
        let model = match Model::new(crate::Utils::minicpm5_path()).await {
            Ok(m) => m,
            Err(e) => {
                let _ = init_tx.send(Err(e.to_string()));
                return;
            }
        };

        let config = ChatConfig {
            temperature: 0.3,
            max_new_tokens: 8192,
            reuse_kv_cache: false,
            enable_thinking: false,
            think_temperature: 0.9,
            think_top_p: 0.95,
            ..Default::default()
        };

        let mut session = match ChatSession::new(&model, config).await {
            Ok(s) => s,
            Err(e) => {
                let _ = init_tx.send(Err(e.to_string()));
                return;
            }
        };

        let has_extension = extension_name.is_some();
        let extension_manager = match crate::Utils::extensions_manager() {
            Ok(s) => s,
            Err(e) => {
                let _ = init_tx.send(Err(e.to_string()));
                return;
            }
        };
        let toolbox =
            match Toolbox::with_harness_tools_sync(extension_name, extension_manager.0.clone()) {
                Ok(tb) => tb,
                Err(e) => {
                    let _ = init_tx.send(Err(e.to_string()));
                    return;
                }
            };
        let agent = Agent::new(toolbox).with_max_rounds(500);

        let _ = init_tx.send(Ok(()));
        listener.on_greeting("Hi, how can I help you".to_string());

        while let Ok(cmd) = cmd_rx.recv() {
            match cmd {
                ChatCommand::Close => break,
                ChatCommand::SendMessage {
                    prompt,
                    enable_thinking,
                    listener: turn_listener,
                    reply_tx,
                } => {
                    turn_listener.on_user(prompt.clone());
                    session.set_thinking(enable_thinking);
                    let mut emitter = StreamEmitter::new(turn_listener.as_ref(), enable_thinking);
                    let tool_mode = if has_extension {
                        ToolMode::On
                    } else {
                        ToolMode::Off
                    };

                    let res = agent
                        .run_with(&mut session, &prompt, tool_mode, |event| match event {
                            AgentEvent::Text(chunk) => emitter.push(&chunk),
                            AgentEvent::ToolCall(call) => {
                                turn_listener.on_tool_call(call.name);
                            }
                            AgentEvent::ToolResult {
                                name,
                                result,
                                failed,
                            } => {
                                turn_listener.on_tool_result(name, result, failed);
                                emitter.reset_round(enable_thinking);
                            }
                            AgentEvent::Done(_) => emitter.finish(),
                            _ => {}
                        })
                        .await;

                    match res {
                        Ok(reply) => {
                            if !emitter.emitted_any && !reply.answer.is_empty() {
                                turn_listener.on_assistant_chunk(reply.answer);
                            }
                            turn_listener.on_assistant_done();
                            let _ = reply_tx.send(Ok(()));
                        }
                        Err(err) => {
                            let msg = err.to_string();
                            turn_listener.on_error(msg.clone());
                            let _ = reply_tx.send(Err(msg));
                        }
                    }
                }
            }
        }
    });
}

#[uniffi::export]
pub async fn start_chat(
    session_id: String,
    extension_name: Option<String>,
    listener: Arc<dyn ChatListener>,
) -> Result<(), FfiChatError> {
    let (cmd_tx, cmd_rx) = mpsc::channel::<ChatCommand>();
    let (init_tx, init_rx) = mpsc::channel::<Result<(), String>>();

    thread::spawn(move || {
        run_session_thread(extension_name, listener, cmd_rx, init_tx);
    });

    let init_res = blocking::unblock(move || init_rx.recv())
        .await
        .map_err(|e| FfiChatError::Chat(e.to_string()))?;

    init_res.map_err(FfiChatError::Chat)?;

    let mut map = chat_sessions()
        .lock()
        .map_err(|e| FfiChatError::Chat(e.to_string()))?;
    map.insert(session_id, ChatSessionHandle { tx: cmd_tx });

    Ok(())
}

#[uniffi::export]
pub async fn send_chat_message(
    session_id: String,
    prompt: String,
    enable_thinking: bool,
    listener: Arc<dyn ChatListener>,
) -> Result<(), FfiChatError> {
    let tx = {
        let map = chat_sessions()
            .lock()
            .map_err(|e| FfiChatError::Chat(e.to_string()))?;
        let handle = map
            .get(&session_id)
            .ok_or_else(|| FfiChatError::Chat(format!("Unknown chat session: {session_id}")))?;
        handle.tx.clone()
    };

    let (reply_tx, reply_rx) = mpsc::channel::<Result<(), String>>();
    tx.send(ChatCommand::SendMessage {
        prompt,
        enable_thinking,
        listener,
        reply_tx,
    })
    .map_err(|e| FfiChatError::Chat(e.to_string()))?;

    let turn_res = blocking::unblock(move || reply_rx.recv())
        .await
        .map_err(|e| FfiChatError::Chat(e.to_string()))?;

    turn_res.map_err(FfiChatError::Chat)
}

#[uniffi::export]
pub fn close_chat(session_id: String) {
    if let Ok(mut map) = chat_sessions().lock() {
        if let Some(handle) = map.remove(&session_id) {
            let _ = handle.tx.send(ChatCommand::Close);
        }
    }
}
