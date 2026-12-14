
package com.example.gitzip

/**
 * Client ID of your GitHub OAuth App (Settings > Developer settings > OAuth Apps,
 * with "Enable Device Flow" ticked). The client ID is public, not a secret.
 */
const val GITHUB_CLIENT_ID = "Ov23libLHHFphqmRrDk3"

/** "workflow" is needed to push changes to .github/workflows files. */
const val GITHUB_SCOPES = "repo workflow"
