# Existing APK installation fixtures

These public debug APKs preserve the exact distributed bytes for clean-install
diagnosis. They are not new releases and must not be offered as production downloads.

| Fixture | Original identity | SHA-256 |
| --- | --- | --- |
| EaglePort-1.1-debug-c0fe48d9.apk | EaglePortOs.apk; 1.1 / 11 | c0fe48d96b19a7635ed42976db0cab01a092a7206f5626deb7fe910834e28e46 |
| EaglePort-2.0.1-debug-3cb5858a.apk | EaglePort-v2.0.1_Pro-debug.apk; 2.0.1 / 20101 | 3cb5858a61fcacbf232325342f3fd5c8e09b13b4a9ddbf5dd688d886db2cf8b3 |

The owner's local `EaglePort-v2.0.2.apk` has the second hash too: renaming that
file did not produce version 2.0.2. Do not replace these fixtures under their names.
Signing keys and passwords are not included.
