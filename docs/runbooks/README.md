# Runbooks

Step-by-step operating procedures. Each runbook holds **everything needed to do the job except
secrets**. Secrets are listed by name and location only, and their values stay in the owner's local
`secrets/` folder or password manager. The repository is public, so never paste a password, key
or token into a runbook.

| Runbook | Use it to |
|---|---|
| [contabo-server-setup.md](contabo-server-setup.md) | Understand, check, repair or rebuild the Contabo server (`5.183.32.37`): ordering, SSH, DNS, Coolify panel, nginx and certificates, PostgreSQL 18, Java, firewall, full inventory, everyday operations, secrets map |
| [contabo-deploy.md](contabo-deploy.md) | Branches, release builds, deploys, rollback, restore, UAT refresh, the GitHub and server one-time setup, adding a client instance |

Server files referenced by these runbooks: [`infra/contabo/`](../../infra/contabo/).
Older operational notes (pre-Contabo, Docker-based deployments) remain in [`docs/ops/`](../ops/).
