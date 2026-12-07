# Connect_SDK

Demonstration of Integration with TSANet API - In Java.

Modules: `connect-library` (the Java client for the TSANet Connect API),
`TSANet-integration-app` (console app), `TSANet-integration-demo` (demo scenarios),
`attachment-receiver` (the storage half of receiving files: the streaming storage SPI and
its four cloud adapters — the HTTPS endpoint that accepts the push is being built in
`tsanetgit/Connect_Gateway`'s attachments-only profile, not here), `connect-e2ee` (optional
end-to-end encryption of cases and notes over `connect-library`; see
[`connect-e2ee/README.md`](connect-e2ee/README.md)), and `demo-ui` (the branded web demo over
the SDK facades, which exercises `connect-e2ee` when given its own keys: a partner can test its
E2EE implementation against the SDK's through the hosted demo, `tsanetgit/Connect_SDK#149`).

## Building

The client code in `connect-library` is generated from the Connect API's OpenAPI
specification at build time, and the build reads that specification from a **sibling
clone** of `tsanetgit/Connect-API-Code` (the `connect.openapi.spec` property in the
root pom resolves to `../Connect-API-Code/connect-core-api/src/main/resources/openapi.yaml`).
A clone of this repository alone does not build.

The working steps, in order:

1. Clone `tsanetgit/Connect-API-Code` beside this repository (the directory must be
   named `Connect-API-Code`) and check out the branch that matches yours: `beta` for
   `main`, `develop` for `develop`. The generated symbols depend on which
   specification the sibling provides, so the branch matters.
2. In this repository, check out `main`, or `develop` for unreleased work (see the
   branch notes below).
3. `mvn install` from the root, or `mvn -pl connect-library -am install` for the
   library alone. JDK 21.

## Branch notes: what builds today

- **`main` and `develop`.** `main` is what works against the released platform: it
  builds against Connect-API-Code `beta`, and releases are cut from it. `publish.yml`
  refuses any commit that isn't on `main`'s first-parent line, so a hotfix or `release/*`
  branch has to merge to `main` first, and the release is cut from the resulting commit on `main`.
  `develop` is where work that needs unreleased API changes lands first: it builds against
  Connect-API-Code `develop`. Library and console PRs target `develop`, including a
  `demo-ui` change that needs library work; a change only to `demo-ui` and its docs, the
  hosted demo or repo config targets `main`. Other docs and skill changes follow what
  they describe: `main` for released behavior, `develop` for unreleased. A library fix
  that can't wait for a promotion goes to `main`, then syncs to `develop`. `develop`
  reaches `main` through one promotion PR once `beta` carries what it needs; that PR
  builds against `beta`, so it stays red until then. `main` is synced into `develop` by
  one PR before the next promotion, or sooner if work on `develop` needs it. Issues
  close on the promotion to `main`, not on the merge into `develop`, because GitHub
  closes issues only on merges into the default branch. `develop` was created from
  `main`, so it carries the same workflows. `main` already builds against
  Connect-API-Code `develop` (the daily `spec-develop` run, green 2026-10-02 to
  2026-10-05).
- **`main` builds.** `tsanetgit/Connect_SDK#44` merged the `oauth` branch on
  2026-08-11 (commit `66f44fe`). `main` builds against the sibling `beta`
  specification and passes the full suite (verified 2026-08-11: `mvn install`,
  JDK 21, 122 tests, 0 failures). Build from `main`; no commit pin is needed.
- **Historical: the Connect Gateway `v0.1.0` certification pin.** Gateway
  `v0.1.0` certified against commit `0f57facd3326` on the `oauth` branch, before
  the merge. The tag `gateway-v0.1.0-certified` keeps that commit reachable now
  that the branch is deleted. The pin is the record of what was certified, not
  the commit to build today.
- Releases are cut from `main` as GitHub Releases; each publishes `connect-library`, from
  2.0.0 `attachment-receiver`, and from the first release that carries it `connect-e2ee`, to
  GitHub Packages. Current version and notes:
  <https://github.com/tsanetgit/Connect_SDK/releases/latest>.

An alternative to the sibling clone, for consumers who need a hermetic build, is
vendoring the specification into the repository and pointing `connect.openapi.spec`
at the vendored file (the pattern the Fin adapter used before it moved to the published
gateway-engine artifact; the Connect Gateway author kit still vendors the spec this way). That
is a maintainer decision and is deliberately not part of this document.

## Claude Code

`.claude/settings.json` enables TSANet's team plugin from the private `tsanetgit/ai-devkit`
repo. It only takes effect if you open this repo in Claude Code and trust the folder. Without
access to that repo, the plugin doesn't install, Claude Code reports that it isn't installed,
and your session otherwise works normally. With access, the plugin updates automatically.
The settings also turn on Claude Code's advisor with Opus, with or without that access. It
uses your own Claude usage, and setting `CLAUDE_CODE_DISABLE_ADVISOR_TOOL=1` turns it off.

## Demo UI documentation

The `demo-ui` module (adopted from `shawn-tsanet/connect-sdk-demo` in
`tsanetgit/Connect_SDK#59`) is documented under [`docs/`](docs/):

- [USER_GUIDE](docs/USER_GUIDE.md): what the demo does and how to drive it
- [RUNBOOK](docs/RUNBOOK.md): build, start, credentials, tunnel, shutdown, and
  [hosting on AWS](docs/RUNBOOK.md#6-optional-hosted-on-aws-ecs-express-mode)
- [azure-deployment](docs/azure-deployment.md): hosting on Azure
- [aws-hosting-options](docs/aws-hosting-options.md): the July 2026 AWS decision
  record, kept as history
- [porting-scope](docs/porting-scope.md): Python/JS/TS follow-on scoping

The root `Dockerfile` builds the demo-ui runtime image; the jar is built outside
docker first (see the Dockerfile header). A hosted deploy must set
`TSANET_DEMO_AUTH_PASSWORD`, or the app runs with no auth gate. An optional
second login for members, with the same rights and a lower upload limit, comes from
`TSANET_DEMO_AUTH_GUEST_USER` (default `guest`) and
`TSANET_DEMO_AUTH_GUEST_PASSWORD`; it is active only when that password is set
(`tsanetgit/Connect_SDK#148`). A guest's `POST`, `PUT` or `PATCH` must declare a
`Content-Length`, and any request's `Content-Length` must be within the limit, 1 GB by default against the operator's 20 GB
(`TSANET_DEMO_AUTH_GUEST_MAX_UPLOAD_BYTES`), so a guest can't send chunked. To give each member team
a workspace of its own on one hosted demo, set `TSANET_DEMO_WORKSPACES` to a JSON list with one entry
per team (`tsanetgit/Connect_SDK#190`): a name, the team's own gate login, and optionally its own
member credentials and E2EE partner keys per environment. Each workspace has its own member sign-in,
case cache, active environment, partner table and upload progress, and its login has the guest's
upload limit. Unset, the demo has the one workspace the operator and guest logins share. The shape and
its rules are in the [RUNBOOK](docs/RUNBOOK.md#6-optional-hosted-on-aws-ecs-express-mode). When the operator pre-loads the member credentials,
`TSANET_DEMO_CREDENTIALS_LOCKED=true` turns Settings into a read-only "Signed in as"
view with the environment switch, and the save and clear endpoints refuse
(`tsanetgit/Connect_SDK#152`). To pre-load those credentials on an ephemeral host,
set the optional `TSANET_DEMO_SEED_BETA_USERNAME` / `_PASSWORD` and
`TSANET_DEMO_SEED_DEV_USERNAME` / `_PASSWORD`: each pair is written into that
environment's store at startup when the store is empty, and never overwrites one. End-to-end encryption is on when
`TSANET_DEMO_E2EE_PRIVATE_JWKS` holds the demo's own private JWK set (generated
by `com.tsanet.demo.E2eeKeyGenerator`, see the RUNBOOK); unset, the demo is
unchanged. On a locked demo the operator's E2EE partner table is read-only too and comes
from `TSANET_DEMO_E2EE_PARTNERS_BETA` / `_DEV`; a configured workspace can still edit its own. Those two, and the `SEED` pairs above, are for the
operator's workspace: a configured workspace takes its credentials and partner keys from its own
entry in `TSANET_DEMO_WORKSPACES`.
