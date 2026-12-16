# M4 WP1: a throwaway ssh host for Claudesk's remote-workspace focus probe (a workspace whose only panels are
# Prompt and Docs). Local only (published on 127.0.0.1), key auth only, no real Claude Code and no credentials:
# `claude` is a stub that passes Claudesk's preflight (`claude auth status --json` → loggedIn) and otherwise
# swallows its input. Started and removed by up.sh / down.sh.
FROM alpine:3.21
RUN apk add --no-cache openssh-server tmux perl zsh bash \
 && adduser -D -s /bin/zsh scratch \
 && passwd -u scratch >/dev/null 2>&1 || true \
 && ssh-keygen -A \
 && printf '%s\n' 'PasswordAuthentication no' 'KbdInteractiveAuthentication no' 'PermitRootLogin no' \
      'AllowUsers scratch' 'AuthorizedKeysFile .ssh/authorized_keys' \
      'AllowTcpForwarding yes' 'AllowStreamLocalForwarding yes' 'StreamLocalBindUnlink yes' >/etc/ssh/sshd_config.d/m4wp1.conf \
 && mkdir -p /scratch-remote && chown scratch:scratch /scratch-remote
COPY --chown=scratch:scratch claude-stub /home/scratch/.local/bin/claude
RUN chmod 755 /home/scratch/.local/bin/claude \
 && mkdir -p /home/scratch/.claudesk/com.claudesk.app /home/scratch/.ssh \
 && echo stub-token-not-a-credential >/home/scratch/.claudesk/cc-oauth-token \
 && echo 'export PATH="$HOME/.local/bin:$PATH"' >/home/scratch/.zprofile \
 && chown -R scratch:scratch /home/scratch && chmod 700 /home/scratch/.ssh
EXPOSE 22
CMD ["/usr/sbin/sshd", "-D", "-e"]
