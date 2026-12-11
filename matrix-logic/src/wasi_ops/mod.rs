mod loader;
pub use loader::*;

mod download;
pub use download::*;

wasmtime::component::bindgen!({
    path: "wit/",
    world: "harness",
});
