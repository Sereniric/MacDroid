# Security

MacDroid pairing creates a random bearer token for each Android device. The backend stores only a SHA-256 hash of the token and supports unpairing by credential revocation.

The implementation is designed for a trusted local network. HTTP is cleartext and is suitable only for development and local-network use. The architecture should use a TLS transport and locally generated certificates before claiming production-ready transport security. No private keys or tokens are committed to the repository.

Uploaded filenames are reduced to basename values, null bytes and oversized names are rejected, and duplicate names receive numeric suffixes. Upload size is bounded. Downloads and deletes resolve paths beneath the upload directory. The pairing approval endpoint is a local explicit-action surface and should be behind a macOS approval UI before public deployment.
