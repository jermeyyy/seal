# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.1.1] - 2026-12-30

### Security
- iOS: leave server trust evaluation to the system. Previously, a certificate could be accepted without the system checks when the host was excluded from CT checks or when CT verification succeeded. This allowed self-signed, expired and wrong-host certificates that iOS would reject. Affects `certificateTransparency {}` with the Ktor Darwin engine and `UrlSessionCtHelper`.

## [0.1.0] - 2026-02-08

### Added
- Initial release

### Changed

### Fixed
