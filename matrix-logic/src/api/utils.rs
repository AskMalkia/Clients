#[uniffi::export]
pub fn ffi_encode_base58(data: Vec<u8>) -> String {
    crate::Utils::to_base58(&data)
}
