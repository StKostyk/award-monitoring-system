#!/bin/bash
# EC2 user data of the demo server (DEMO_DEPLOYMENT §3). Replace __DEPLOY_PUBKEY__ with the public deploy key.
# Safe to run again over SSH when a first boot stopped part-way.
set -euxo pipefail
export DEBIAN_FRONTEND=noninteractive

if [ ! -f /swapfile ]; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
fi
swapon --show=NAME --noheadings | grep -qx /swapfile || swapon /swapfile
grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab

cat > /etc/ssh/sshd_config.d/00-hardening.conf <<'EOF'
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
PubkeyAuthentication yes
EOF
systemctl try-reload-or-restart ssh

apt-get update
apt-get install -y unattended-upgrades ca-certificates curl jq
cat > /etc/apt/apt.conf.d/20auto-upgrades <<'EOF'
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
EOF
systemctl enable --now unattended-upgrades

install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
ARCH=$(dpkg --print-architecture)
REPO_LINE="https://download.docker.com/linux/ubuntu $(lsb_release -cs) stable"
echo "deb [arch=${ARCH} signed-by=/etc/apt/keyrings/docker.asc] ${REPO_LINE}" > /etc/apt/sources.list.d/docker.list
apt-get update
apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
systemctl enable --now docker

id deploy >/dev/null 2>&1 || useradd -m -s /bin/bash -G docker deploy
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
echo '__DEPLOY_PUBKEY__' > /home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys
install -d -m 750 -o deploy -g deploy /opt/award

# dc: the Compose call of the deploy job (both files, both env files) from any directory, shell or sudo
cat > /usr/local/bin/dc <<'DC'
#!/bin/sh
cd /opt/award && exec docker compose -f docker-compose.yaml -f docker-compose.prod.yml \
  --env-file .env.prod --env-file .env.release "$@"
DC
chmod 755 /usr/local/bin/dc
