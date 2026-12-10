# Demo Deployment Runbook

Single-host deployment for the thesis defense (ADR-021, addendum 2026-11-11): Docker Compose with
`docker-compose.prod.yml` on one AWS EC2 instance, Caddy for TLS, Gmail SMTP for mail, backups to S3 in a second region.
The same configuration is rehearsed on a workstation with `SITE_ADDRESS=localhost`.

---

## 1. Configuration

Copy `.env.prod.example` to `.env.prod` (ignored by git) and fill it in.

| Variable | Value |
|---|---|
| `SITE_ADDRESS` | Domain, `<server-ip>.sslip.io`, or `localhost` for a rehearsal; also the host name in the SMTP greeting |
| `BACKEND_IMAGE`, `FRONTEND_IMAGE` | Not in `.env.prod` on the server: the deploy job writes them to `.env.release` (GHCR `main-<sha>` tags); `award-backend:prod` / `award-frontend:prod` when built locally |
| `POSTGRES_*`, `REDIS_PASSWORD`, `MINIO_ROOT_*` | Generated random values (`openssl rand -base64 24`) |
| `MINIO_APP_USER`, `MINIO_APP_PASSWORD` | The backend's MinIO account, created by the one-shot `minio-init` service with rights on the objects of `award-documents` only (no bucket settings, policies or admin); the root account stays with MinIO |
| `MINIO_KMS_SECRET_KEY` | Encryption key of the document objects, see below |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` | Gmail SMTP: `smtp.gmail.com`, `587`, the Gmail address and an app password (Google Account → Security → App passwords; needs 2-Step Verification), revoked after the defense |
| `MAIL_FROM` | The same Gmail address; a relay such as Brevo sending as a `@gmail.com` address fails Gmail's DMARC check, and Brevo paused the account after the first such mail (2026-11-26) |
| `MAIL_FROM_NAME` | Display name in the From header (default `Award Monitoring System`; empty sends the bare address) |
| `ALLOWED_EMAIL_DOMAINS` | Domains accepted at registration (default `chnu.edu.ua`) |
| `APP_BRAND` | Brand of the sign-in and error pages (`chnu` default, `neutral`); keep it equal to the `id` in the frontend's `brand.json` |
| `APP_SIGN_IN_THEME` | Look of the sign-in, error and 429 pages: `catalogue` (default), `sky` or `rushnyk`; read at start (`docker compose up -d app` applies it, no rebuild); any other value stops the start |
| `JWK_KEY_ID`, `JWK_PRIVATE_KEY`, `JWK_PUBLIC_KEY` | Token signing key, see below |
| `FLYWAY_LOCATIONS`, `DEMO_PASSWORD_HASH` | Demo accounts, see below |

**Signing key.** PEM bodies on one line (the loader ignores the header lines and whitespace):

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwk.pem
openssl pkey -in jwk.pem -pubout -out jwk.pub.pem
grep -v -- ----- jwk.pem | tr -d '\n'        # JWK_PRIVATE_KEY
grep -v -- ----- jwk.pub.pem | tr -d '\n'    # JWK_PUBLIC_KEY
```

Changing the key signs every user out; keep it for the life of the environment.

**Document encryption key.** MinIO encrypts every document object with one static key (SSE-S3). The value is a
name and 32 random bytes in base64:

```bash
echo "award-key:$(openssl rand -base64 32)"
```

Losing or changing the key makes every stored document unreadable: keep a copy with the backups, never in the
repository. The MinIO image is `cgr.dev/chainguard/minio` (MinIO publishes no images of its own any more); it runs
as root so that it owns its volume.

**Upload limits.** nginx accepts request bodies up to 11 MB on the API paths and Spring up to 10 MB per file and
11 MB per request; Caddy sets no body limit. A larger upload is answered by nginx with the same
`urn:awards:problem:file-too-large` problem details as the application. Per user, the application accepts at most
50 MB of documents and 20 uploads a minute (`APP_DOCUMENTS_USER_QUOTA`, `APP_DOCUMENTS_UPLOAD_RATE`).

**Request limits.** Per client address: 600 requests a minute to the sign-in and token endpoints
(`AUTH_RATE_LIMIT_PER_MINUTE`) and 120 to the public API (`PUBLIC_RATE_LIMIT_PER_MINUTE`); per account, 10 sign-in
posts a minute (`AUTH_ACCOUNT_RATE_LIMIT_PER_MINUTE`); per signed-in user, 600 API requests a minute
(`API_RATE_LIMIT_PER_MINUTE`) and 5 reports or exports a minute (`EXPORT_RATE_LIMIT_PER_MINUTE`). The address
budgets assume that the proxy passes the client address in `X-Forwarded-For`; refusals are counted in
`award_rate_limited_total`.

**Malware scanner.** The `clamav` service (`clamav/clamav:stable`, no published port) scans every upload; the
backend waits for it to be healthy, which takes one to three minutes after a start while the signatures load, and
refuses uploads while it is down. It needs about 1 GB of memory, up to 1.9 GB while it reloads new signatures
next to the old ones (its limit is 2.9 GB, section 3), and keeps its signatures in the `clamav_data`
volume; `freshclam` inside the container updates them every two hours, so the server needs outbound HTTPS. On the
very first start the full signature download can take longer than the health check allows (about 5.5 minutes);
if `docker compose up` then reports `clamav` unhealthy, wait until `docker compose ps clamav` shows `healthy` and
run `docker compose up -d` again.

**Demo accounts.** `db/seed/demo` creates `admin`, `rector`, `dean.fmi`, `secretary.fmi` and `employee.fmi`
at `@demo.example` (a reserved domain, so no mail reaches a real mailbox) with one shared password. Set
`FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/seed/demo` and the bcrypt hash of the password, in single
quotes because it contains `$`:

```bash
docker run --rm httpd:2.4-alpine htpasswd -nbB -C 12 "" 'the-demo-password' | tr -d ':\n'
```

The same location adds sample data for the university analytics: 120 employees `<faculty>.<surname><n>` in three
departments of each of the twelve faculties, about 600 approved awards of 2017-2026 (the Institute of Physical,
Technical and Computer Sciences grows, the Faculty of Pedagogy lags behind, Economics leads), eight awards of
`employee.fmi` and four pending awards outside FMI. It stores no documents, so neither the duplicate model nor the
OCR thresholds learn from it.

Without `DEMO_PASSWORD_HASH` the seed creates nothing. The seed only inserts: a new hash later does not change
the password of accounts that already exist. To change it, set the new hash in `.env.prod` and in the database:
`update users set password_hash = '<hash>' where email_address like '%@demo.example'` (through
`tools/demo-db.ps1 -File`, so the `$` signs are not expanded by a shell).

**University brand.** The frontend image ships the ChNU brand (`brand/brand.json` with `"id": "chnu"`, the crimson
theme and the ChNU names). Until the university approves the use of its own logo, the ChNU brand carries mark 9
«Книга-сходи», the same mark and icons as the neutral brand (9.7.11); the university logo replaces
`brand/chnu/logo.svg`, `brand/icons/*` and the backend's `static/login-assets/chnu/logo.svg`. Another university mounts its own file and logo read-only over the image's, for example in an override of
the `frontend` service:

```yaml
    volumes:
      - ./brand/brand.json:/usr/share/nginx/html/brand/brand.json:ro
      - ./brand/logo.svg:/usr/share/nginx/html/brand/<id>/logo.svg:ro
      - ./brand/manifest.webmanifest:/usr/share/nginx/html/brand/manifest.webmanifest:ro
      - ./brand/icons:/usr/share/nginx/html/brand/icons:ro
```

The manifest and the icons (`icon-192.png`, `icon-512.png`, `icon-maskable-512.png`, `apple-touch-icon.png`)
give the installed app its name and icon; the neutral set is in the image under `brand/neutral/`
(`frontend/public/brand/neutral/`) and is copied with the brand file. No rebuild is needed: the service worker
fetches `/brand/**` from the network first.

**Service worker.** nginx serves `ngsw-worker.js`, `ngsw.json` and `safety-worker.js` with `Cache-Control:
no-cache`, so a new image reaches installed apps on their next check. If a release leaves clients stuck on a broken
worker, the kill switch is to serve `safety-worker.js` as `ngsw-worker.js` (or remove `ngsw.json`) in the running
container: the worker unregisters itself and the app works without it (ADR-013, addendum 2026-10).

The `id` must name a theme compiled into the image (`chnu`, `neutral`); anything else falls back to the neutral
theme. The sign-in and error pages come from the backend and take their brand from `APP_BRAND` (same ids, logo
built into the backend image). Format and rules: [UI guidelines](../frontend/UI_GUIDELINES.md) §1 and §7.

---

## 2. Local rehearsal

The rehearsal uses its own project name, so its volumes are separate from the development stack. The container
names are shared, so the development stack is stopped first (its data stays in its volumes).

```bash
docker compose stop && docker compose rm -f
P="docker compose -p award-prod -f docker-compose.yaml -f docker-compose.prod.yml --env-file .env.prod --profile local-mail"
$P build app frontend
$P up -d --wait
```

For the rehearsal, `.env.prod` uses `SITE_ADDRESS=localhost`, `SMTP_HOST=mailpit`, `SMTP_PORT=1025`, any
`SMTP_USERNAME`/`SMTP_PASSWORD`, and `SMTP_STARTTLS_REQUIRED=false`. Caddy issues a certificate from its own
local authority, so the browser shows a certificate warning once.

Afterwards: `$P down -v` (removes only the rehearsal volumes), then `docker compose up -d` for development.

---

## 3. Server deployment

**Server.** One EC2 `m7i-flex.large` (2 vCPU, 8 GB) in `eu-central-1`, Ubuntu 24.04 LTS, an encrypted 40 GB gp3
volume, an Elastic IP (`SITE_ADDRESS=<ip>.sslip.io`), a security group with 80 and 443 open and 22 for key sign-in
only. Install Docker Engine with the Compose plugin and a 2 GB swap file, sign Docker in to GHCR with a read-only
token (`docker login ghcr.io`), create the deploy directory (`DEMO_DIR`) and put `.env.prod` there (section 1).
Set up the backup bucket and its account (section 4) before the first start.

The steps with the AWS CLI (profile with EC2, S3, IAM, CloudWatch and Budgets rights; Git Bash needs
`MSYS_NO_PATHCONV=1` for `/dev/sda1`). `infra/demo/server-init.sh` is the user data: swap file, `sshd` with key
sign-in only and no root sign-in, `unattended-upgrades`, Docker Engine with the Compose plugin, the user `deploy`
(group `docker`, the deploy key in `authorized_keys`) and `/opt/award`.

The commands run in Git Bash in a directory outside the repository, so the private keys can never be committed;
`REPO` is the repository checkout.

```bash
mkdir -p ~/award-demo && cd ~/award-demo && export AWS_REGION=eu-central-1
ssh-keygen -t ed25519 -N "" -f admin_ed25519; ssh-keygen -t ed25519 -N "" -f deploy_ed25519
sed "s|__DEPLOY_PUBKEY__|$(cat deploy_ed25519.pub)|" "$REPO/infra/demo/server-init.sh" > user-data.sh
aws ec2 import-key-pair --key-name award-demo-admin --public-key-material fileb://admin_ed25519.pub
SG=$(aws ec2 create-security-group --group-name award-demo --description "Award demo: web and SSH" \
  --vpc-id <default-vpc> --query GroupId --output text)
aws ec2 authorize-security-group-ingress --group-id $SG --ip-permissions \
  'IpProtocol=tcp,FromPort=80,ToPort=80,IpRanges=[{CidrIp=0.0.0.0/0}]' \
  'IpProtocol=tcp,FromPort=443,ToPort=443,IpRanges=[{CidrIp=0.0.0.0/0}]' \
  'IpProtocol=udp,FromPort=443,ToPort=443,IpRanges=[{CidrIp=0.0.0.0/0}]' \
  'IpProtocol=tcp,FromPort=22,ToPort=22,IpRanges=[{CidrIp=0.0.0.0/0}]'
aws ec2 run-instances --image-id <ubuntu-24.04-amd64-ami> --instance-type m7i-flex.large \
  --key-name award-demo-admin --security-group-ids $SG --user-data file://user-data.sh \
  --block-device-mappings 'DeviceName=/dev/sda1,Ebs={VolumeSize=40,VolumeType=gp3,Encrypted=true}' \
  --metadata-options HttpTokens=required --maintenance-options AutoRecovery=default
aws ec2 allocate-address --domain vpc; aws ec2 associate-address --instance-id <id> --allocation-id <eipalloc>
aws cloudwatch put-metric-alarm --alarm-name award-demo-reboot-on-instance-check --namespace AWS/EC2 \
  --metric-name StatusCheckFailed_Instance --dimensions Name=InstanceId,Value=<id> --statistic Maximum \
  --period 60 --evaluation-periods 2 --datapoints-to-alarm 2 --threshold 1 \
  --comparison-operator GreaterThanOrEqualToThreshold --alarm-actions arn:aws:automate:eu-central-1:ec2:reboot
aws budgets create-budget --account-id <account> --budget '{"BudgetName":"award-demo-monthly",
  "BudgetLimit":{"Amount":"10","Unit":"USD"},"TimeUnit":"MONTHLY","BudgetType":"COST"}' \
  --notifications-with-subscribers '[{"Notification":{"NotificationType":"ACTUAL",
  "ComparisonOperator":"GREATER_THAN","Threshold":100,"ThresholdType":"PERCENTAGE"},
  "Subscribers":[{"SubscriptionType":"EMAIL","Address":"<my address>"}]}]'
```

`cloud-init status` on the server says `done` when the user data finished (log in
`/var/log/cloud-init-output.log`). Check the host key before pinning it: the ed25519 line of
`ssh-keyscan -t ed25519 <ip>` must match the one between `BEGIN SSH HOST KEY KEYS` and `END` in
`aws ec2 get-console-output --instance-id <id> --latest`. `.env.prod` goes to `/opt/award` with mode 600, and the GHCR
token goes in on standard input: `docker login ghcr.io -u <github-user> --password-stdin` as `deploy`.

**Commands on the server.** Every Compose call names both files and both env files, as the deploy job does.
`server-init.sh` installs `/usr/local/bin/dc`, which changes to `/opt/award` and runs `docker compose -f
docker-compose.yaml -f docker-compose.prod.yml --env-file .env.prod --env-file .env.release` with the given
arguments: `sudo dc ps`, `sudo dc start app backup` and so on, in an interactive session, a one-line SSH command or
under `sudo` (relative paths in the arguments are relative to `/opt/award`). A bare `docker compose` reads only
`docker-compose.yaml`:
it knows no `backup` or `caddy` and refuses `start app` or `start frontend` with "missing dependency mailpit"
(checked with `--dry-run` on 2026-11-28). From the workstation, `tools/demo-ssh.ps1 '<command>'` runs a command as
root in `/opt/award` and `tools/demo-db.ps1 '<sql>'` (or `-File`) runs SQL in `award-postgres`.

**Uptime.** A Route 53 health check requests `https://<DEMO_HOST>.sslip.io/.well-known/openid-configuration` over
HTTPS every 30 seconds from several AWS regions and turns unhealthy after 3 failed requests (no answer, a status
other than 2xx or 3xx, or no `issuer` in the first 5 120 bytes of the body). It does not validate the certificate. The CloudWatch alarm `award-demo-uptime` in `us-east-1` (where Route 53 publishes its
metrics) goes to ALARM after 2 unhealthy minutes and mails through the SNS topic `award-demo-uptime`; the recovery
mails too. `infra/demo/uptime-monitor.sh <DEMO_HOST> <alert-email>` creates or updates all three; it is safe to run
again, and a new address needs the confirmation link that AWS mails to it. The health check costs about 1.50 USD a
month (HTTPS and string matching on an AWS endpoint), within the 10 USD budget. The script replaces a health check
of the same address whose type or interval differs, since Route 53 cannot update those. With a new Elastic IP, run the script with the new
address and delete the old health check (`aws route53 delete-health-check --health-check-id <id>`).

`.github/workflows/uptime.yml` makes the same request daily and on demand (`workflow_dispatch`) and also fails when
the certificate expires within 14 days (Caddy renews 30 days ahead); GitHub mails a failed run. It is only a
fallback: GitHub drops most scheduled runs of a repository with little activity (3 of 48 half-hourly runs on
2026-11-27) and disables the schedule after 60 days without activity, after which it has to be enabled again in the
Actions tab. It reads the repository variable `DEMO_HOST`, is skipped while it is empty and
uses the workflow file on `main`. Both assume `SITE_ADDRESS=<DEMO_HOST>.sslip.io`; with a real domain, change the
address in the script and the workflow.

**Deploy job.** `deploy-demo` in `.github/workflows/ci-cd.yml` runs after every push to `main` whose images were
built and scanned. It needs:

| Where | Name | Value |
|---|---|---|
| Repository variable | `DEMO_HOST` | The Elastic IP; while it is empty the job is skipped (a job condition cannot read environment variables) |
| Environment `demo`, variables | `DEMO_USER`, `DEMO_DIR`, `SITE_ADDRESS` | SSH user, deploy directory, the public address |
| Environment `demo`, secrets | `DEMO_SSH_KEY` | Private key of a key pair used only for deploys, its public key in `~/.ssh/authorized_keys` of `DEMO_USER` |
| | `DEMO_KNOWN_HOSTS` | `ssh-keyscan -t ed25519 <ip>`, checked against the instance's console output; a changed host key fails the job |

In the repository settings, the `demo` environment allows deployments from `main` only and requires my approval,
so a workflow edited on another branch never receives the deploy key.

The job scans the two `main-<sha>` images it is about to deploy with Trivy and stops on a critical vulnerability
that has a fix (also on a rollback, so an old tag with a known hole is refused). A finding whose fix exists only on a
newer major line than the one in use is accepted in `.trivyignore` with the affected feature, the reason the
application is not exposed and an expiry date; after that date the scan fails again. It then copies
`docker-compose.yaml`, `docker-compose.prod.yml`, `infra/caddy/Caddyfile`, `infra/minio/`, `infra/backup/` and
`infra/demo/deploy.sh` to `DEMO_DIR`, writes `.env.release` with the image names, then runs `deploy.sh` over SSH
with no input: `pull`, `build backup`, start `postgres`, the pre-deploy dump (section 4), `up -d --wait` with
`--env-file .env.prod --env-file .env.release`, and a check that `app`, `frontend` and `ocr` run the images of
`.env.release` (the job fails otherwise, so a deploy that stopped early cannot pass on the old containers). Every
`docker compose` call in it reads no stdin; `infra/demo/test.sh` checks that with a stub `docker` and runs in
`code-quality` on every pipeline run, in the deploy job before anything reaches the server, and in `tools/gate.ps1`
(also `-StaticOnly`) when `infra/demo/` changes. Its
smoke test waits up to
five minutes for `https://<SITE_ADDRESS>/.well-known/openid-configuration` to answer with the issuer
`https://<SITE_ADDRESS>` and fails when a service other than `minio-init` is unhealthy or exited; a failure prints
the last 50 log lines of those services. On the very first start the ClamAV signature download can outlast the
wait (section 1): run the job again once `clamav` is healthy.

**Rollback.** When a deploy breaks the demo (the smoke test fails, or a feature fails after a green run) and a fix
would take longer than the next session with users, I roll back to the last release that worked. Actions → CI/CD
Pipeline → Run workflow on `main` with `image_tag` set to that `main-<sha>` (the tags of earlier runs are in GHCR):
the build and test jobs are skipped and the job deploys that tag; a run started from another branch is skipped. The
job reads the highest `V###` migration of that commit and compares it with the applied schema
(`flyway_schema_history`):

- **No migration in between:** the job deploys the old images; the database stays as it is.
- **The database is newer:** Flyway on the old image would refuse the unknown migrations, so the job fails before
  it stops anything and names the pre-deploy dump it would restore. Run it again with `restore_database` checked:
  it takes a dump of the current state, stops `app` and `backup`, restores the newest pre-deploy dump within the
  release's schema and starts the old images. The job log lists the pending erasure requests before and after the
  restore: a request missing after it is entered again through psql. Every change after that dump (accounts,
  awards, decisions) is lost;
  uploaded objects stay in MinIO and the document sweep removes those no row points to. A fix forward is
  usually cheaper than a rollback across a migration: prefer it when the defect is small.
- **No dump that old** (expired after `BACKUP_KEEP_DAYS`, or the migration came before the first pre-deploy dump):
  the job fails; restore a nightly backup from before the migration (section 4) with `app` stopped, then dispatch
  the tag.

A failed restore leaves the database unchanged and `app` stopped, while `.env.release` already names the old images:
dispatch the latest tag again (no restore needed, the schema matches), rather than `sudo dc start` or `up` by hand,
which would recreate `app` from the old image. Once the fix is on `main`, its deploy applies the migrations again.

**Limits.** Every service logs through `json-file` with `max-size: 10m` and `max-file: 5`, so its logs stay under
about 50 MB. Each has a `mem_limit` of about 1.5 times its peak measured on the rehearsal stack (Feature 9.2 PRD
§10 run notes), rounded up to 64 MB steps:

| Service | Limit | | Service | Limit |
|---|---|---|---|---|
| `clamav` | 2 944 MB | | `postgres` | 256 MB |
| `backup` | 1 152 MB (768 MB tmpfs) | | `caddy`, `minio-init` | 128 MB |
| `app` | 1 024 MB, `MaxRAMPercentage=60` | | `frontend`, `redis` | 64 MB |
| `minio` | 512 MB | | `ocr` | 768 MB, 1 CPU (ADR-025) |

7 040 MB for these services (7 232 MB with the one-shot `backup-bucket-init` and the local `mailpit`, which the
check also counts), which leaves about 0.75 GB and the swap to the host on an 8 GB instance. The `ocr` limit is the one of
Feature 3.2 AC-1.4: one job peaks at about 460 MB on a 40-megapixel image (measured 2026-11-30), and up to nine
queued bodies of 10 MB sit in its heap; the budget of the check in `infra/backup/test.sh` went from 6.5 to 7.25 GB
with it. A container that exceeds
its limit is killed and restarted (`docker inspect -f '{{.State.OOMKilled}}'`); raise that one limit in
`docker-compose.prod.yml` and redeploy. The backend has a fixed address in the Compose network, so the frontend
proxy keeps reaching it after a deploy or a restore recreates the container. The backup stages the copied
documents and their archive in a 768 MB tmpfs (so plaintext never reaches the disk), which holds a document store
of about 350 MB; beyond that the run fails with a write error and the health check turns `unhealthy` the next
day: then raise the tmpfs and the limit together.

**Runs.** Run the manual verification below against the public address, and the drill of section 4 once. Run
one backend instance: the hourly overdue job is a plain `@Scheduled` task without a lock, so a second instance
would send the overdue notices twice.

---

## 4. Backups and restore

The `backup` service of `docker-compose.prod.yml` (image from `infra/backup/`) runs `backup.sh` daily at
`BACKUP_CRON`, 04:30 Kyiv time by default, after the erasure job (02:30) and the retention job (04:00). A run
uploads `db-<T>.dump.age` (`pg_dump -Fc`), then `documents-<T>.tar.age` (every object of `award-documents`, read
through the MinIO API with the backend's own account), then `manifest-<T>.json` (sizes, SHA-256 of both files,
counts of users, awards and objects, the backend image). Both files are encrypted with `age` to a public key; the
server cannot read them. A run that fails at any point uploads no manifest. The health check turns `unhealthy` when
no run succeeded in the last 26 hours (`docker compose ps backup`). The time of the last success and the run lock
live on the volume `backup_state` (`/var/lib/backup`): every deploy recreates the container, since the manifest
records the backend image, and the health check still measures from the last success; a restore container mounts the
same volume and refuses to start while the service is running a backup.

| Variable | Server | Rehearsal |
|---|---|---|
| `BACKUP_AGE_RECIPIENT` | public key (`age1...`) | same |
| `BACKUP_REMOTE` | `s3:<bucket>` | `s3:award-backups` (created by `backup-bucket-init`, profile `local-mail`) |
| `BACKUP_KEEP_DAYS` | `0` (the lifecycle rule expires) | `14` (`backup.sh` deletes older files itself) |
| `RCLONE_CONFIG_S3_PROVIDER`, `_REGION`, `_ENDPOINT` | `AWS`, `eu-north-1`, empty | `Minio`, any, `http://minio:9000` |
| `RCLONE_CONFIG_S3_ACCESS_KEY_ID`, `_SECRET_ACCESS_KEY` | the backup account | the MinIO root account |
| `BACKUP_CRON` | `30 4 * * *` | same |

**Bucket and account.** One S3 bucket in `eu-north-1` (a second EU region), public access blocked, default
encryption on, versioning on, and a lifecycle rule that expires every object 14 days after its upload and every
overwritten version 14 days after the overwrite. The backup's IAM user has one policy: `s3:ListBucket` on the
bucket and `s3:GetObject`, `s3:PutObject` on its objects; no delete and no access to older versions. A stolen
server key can add files but neither read old ones in clear nor remove them: an overwrite keeps the earlier version,
which my own account restores.

```bash
B=award-backups-$(openssl rand -hex 3); R="--region eu-north-1"
aws s3api create-bucket --bucket $B $R --create-bucket-configuration LocationConstraint=eu-north-1
aws s3api put-public-access-block --bucket $B $R --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-encryption --bucket $B $R --server-side-encryption-configuration \
  '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}'
aws s3api put-bucket-versioning --bucket $B $R --versioning-configuration Status=Enabled
aws s3api put-bucket-lifecycle-configuration --bucket $B $R --lifecycle-configuration \
  '{"Rules":[{"ID":"expire-14-days","Status":"Enabled","Filter":{},"Expiration":{"Days":14},
  "NoncurrentVersionExpiration":{"NoncurrentDays":14}},{"ID":"drop-delete-markers","Status":"Enabled",
  "Filter":{},"Expiration":{"ExpiredObjectDeleteMarker":true}}]}'
aws iam create-user --user-name award-demo-backup
aws iam put-user-policy --user-name award-demo-backup --policy-name award-demo-backup-bucket --policy-document \
  "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Effect\":\"Allow\",\"Action\":\"s3:ListBucket\",
  \"Resource\":\"arn:aws:s3:::$B\"},{\"Effect\":\"Allow\",\"Action\":[\"s3:GetObject\",\"s3:PutObject\"],
  \"Resource\":\"arn:aws:s3:::$B/*\"}]}"
aws iam create-access-key --user-name award-demo-backup   # the RCLONE_CONFIG_S3_* pair of .env.prod
```

**Keys apart.** `age-keygen -o backup.key` on my workstation; the public key goes into `.env.prod`, the file
`backup.key` into my password manager next to `.env.prod` and a copy of `MINIO_KMS_SECRET_KEY`, and never to the
server or the bucket. On Windows without `age`, the backup image generates the pair in Git Bash (a PowerShell
5 redirect writes UTF-16, which `age` cannot read):
`docker run --rm --entrypoint age-keygen award-backup:prod > backup.key`. The archive holds the plain document
content (inside `age`), so a restore to a new server works with a new `MINIO_KMS_SECRET_KEY`.

**Erased and expired data.** Backups are never edited: an erased account or an expired record leaves every backup
at most 14 days after the nightly job removed it. A restored database may hold erasure requests that fell due after
its dump; with `app.jobs.catch-up-on-start` (on in the `production` profile) the backend runs the erasure job, the
retention job and the document sweep one minute after every start, so they are carried out before the next night.

**Restore** (`P` as in section 2; on the server `P="sudo dc"`, section 3):

```bash
$P exec backup rclone lsf s3:<bucket> | grep manifest     # pick the time T
$P stop app backup
$P run --rm -v ./backup.key:/run/backup.key:ro backup restore.sh <T>
$P start app backup                                        # the catch-up runs one minute later
```

`restore.sh` refuses before writing anything when the manifest is missing, a file's SHA-256 differs from the
manifest, the key cannot decrypt ("cannot decrypt: check the key file") or `app` still holds database sessions. It
restores the database in one transaction (it drops and recreates the schema `public` and replays the dump through
`psql --single-transaction`, since `pg_restore --clean` cannot drop the inherited keys of the audit partitions;
a failure leaves the database as it was), replaces the objects of
`award-documents` with those of the archive, prints the restored counts beside the manifest's, and lists the pending
erasure requests whose date has passed. An erasure cancelled or a legal hold placed after the dump is not in the
restored database: check that list and repeat such a cancellation or hold through psql before `$P start app`.
Delete `backup.key` from the server afterwards.

The manifest is not signed: the backups are written on the server, so a signing key would sit there too. Someone
holding the backup account's key could therefore add a forged backup encrypted to the public key, though not read
or remove the real ones. Restore only a time I picked from the nightly runs and compare the printed counts with the
manifest before starting `app`.

**Pre-deploy dumps.** Before every deploy the job runs `predeploy.sh dump` in a one-off `backup` container:
`pg_dump -Fc` of the running database to `/var/lib/backup/predeploy/predeploy-<T>-v<N>.dump` on the volume
`backup_state`, `N` being the highest applied migration. It waits for a running nightly backup (the same lock) and
keeps the newest `BACKUP_PREDEPLOY_KEEP` (5) plus the newest dump of every other schema, so a run of deploys without
migrations never pushes out the dump a rollback across one needs. Dumps older than `BACKUP_KEEP_DAYS` go at the
next deploy or nightly backup, whichever comes first, so an erased account leaves them within the same 14 days as
the remote backups. The dumps are not encrypted: they sit on the server's disk next
to the database they copy, in a directory only root can read, and never leave it. They hold no document objects;
the restore of a rollback (section 3) needs none, since migrations do not change the objects. `predeploy.sh restore`
refuses while `app` holds database sessions and replays the dump in one transaction, like `restore.sh`.

**Drill** (once before the defense, and after any change of `infra/backup/`): the steps 4 to 8 of the Feature 9.2
manual verification on the rehearsal stack: one backup, a new draft with a PDF, an erasure due after the dump, the
restore, then the start with the catch-up. `infra/backup/test.sh` checks the scripts against the development stack
(`docker compose up -d postgres minio`).

---

## Manual verification

Rehearsal on a workstation, `.env.prod` as in section 2 with the demo seed enabled and the password
`Demo-pass-2026`.

1. Run the commands in section 2. Expected: all containers healthy; `docker ps` shows published ports only for
   `award-caddy` (80, 443) and `award-mailpit` (1025, 8025).
2. Open `http://localhost`. Expected: redirect to `https://localhost`; after accepting the certificate warning
   the application loads.
3. Open `https://localhost/.well-known/openid-configuration`. Expected: `"issuer":"https://localhost"`.
4. Sign in as `admin@demo.example` / `Demo-pass-2026`. Expected: the home page; the browser address stays on
   `https://localhost` through the whole sign-in (never `http://` or `:80`).
5. In the developer tools, Application → Cookies. Expected: `JSESSIONID` is `Secure` and `HttpOnly`.
6. Sign out, choose "Forgot password", enter `employee.fmi@demo.example`. Expected: the message arrives in
   Mailpit at `http://localhost:8025`, sent from `MAIL_FROM`.
7. Open `https://localhost/swagger-ui/index.html`. Expected: 404, not Swagger UI (API documentation is
   disabled in production).
8. `docker logs award-backend | grep -c '"level":"DEBUG"'`. Expected: `0`.
9. `docker exec award-redis redis-cli ping`. Expected: `NOAUTH Authentication required.`
10. `curl -k https://localhost/api/v1/public/achievements` without a token. Expected: 200 and a JSON page; the answer
    carries `Cache-Control: no-store`. The public limit counts requests per client address in Redis (120 a minute
    by default); it is not applied while Redis is down.
11. Clean up as in section 2. Expected: `docker compose up -d` brings the development stack back with its data.
