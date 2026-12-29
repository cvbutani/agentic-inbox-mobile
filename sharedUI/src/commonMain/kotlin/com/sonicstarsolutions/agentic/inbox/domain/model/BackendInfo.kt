package com.sonicstarsolutions.agentic.inbox.domain.model

/**
 * The backend this app is built for. One source for every mention of it, so the name and link
 * cannot drift apart. User-facing wording lives in Compose string resources:
 * `backend_requirement` and `backend_repo_link`.
 *
 * The app targets the Sonic Star fork of agentic-inbox only; the upstream cloudflare/agentic-inbox
 * lacks features the app expects (see docs/PUBLIC_BACKEND_MIGRATION.md).
 */
object BackendInfo {
    const val NAME = "agentic-inbox"

    const val REPO_URL = "https://github.com/SonicStar-Solutions/agentic-inbox"
}
