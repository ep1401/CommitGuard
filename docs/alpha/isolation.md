# Isolated test worker contract

The release evaluation covers **trusted synthetic tests on a disposable single-user Linux worker**. Docker Desktop was tested for functional compatibility only. The application must never carry production credentials or private data. A privileged Docker user, hostile test code or compromised daemon is outside the threat model.

## Before a run

1. Allocate a fresh VM with a maintained local Docker Engine, no other workloads or data volumes, no shared host directories, no SSH agent, no registry or release credentials, no cloud identity and no production access. Use one test JVM at a time. Do not reuse a daemon, forward its socket or expose daemon TCP. Inspect the worker and pinned image IDs. Require dedicated administration for the whole run.
2. Follow the [quick start](quick-start.md) to build and load the patched Kafka archive during provisioning. Stage the [runtime references](images.txt) and reviewed dependency cache before isolation. Include the [two test properties](../../validation/consumer/src/test/resources/testcontainers.properties). For the full reactor, warm the same Maven cache with `mvn -B -ntp -DskipTests clean verify` during trusted provisioning. Run the tests offline. Do not run unreviewed fork code on a trusted worker.
3. Restrict host input, output and routed traffic at the worker boundary. Keep Docker bridge isolation enabled. The controller needs loopback ports for Kafka, PostgreSQL and Ryuk. The application needs its own bridge gateway for the authenticated checkpoint. No other host services should listen on that bridge. Inspect the effective firewall and use controlled connection checks. Restrict external access independently of any JVM setting.
4. With the policy in place, run `mvn -o -B -ntp clean verify`, then `python3 scripts/check-evidence.py`. Use the preloaded repository path via -Dmaven.repo.local if necessary. Run the separate [consumer](consumer.md). Before releasing a new worker image, run `python3 validation/check-cleanup.py /absolute/path/to/preloaded/reactor-cache` from the root on Linux with Python 3.10+. It creates a throwaway reactor and deliberately terminates its own Failsafe fork. Only exit 23 with the expected resource IDs and verified removal counts as success. This is separate from the normal regression suite.
5. Check for residual resources, retain sanitized evidence and destroy the worker. Stop on any change to the isolation assumptions. Do not disable Ryuk to recover a green build.

## Hosted isolation

The [hosted verification](../../.github/workflows/verify.yml) uses a fresh Ubuntu ARM64 runner. The build helper is removed during provisioning. A separate private daemon imports the local archive and pulls the other three images. The tests restart that daemon inside an unshared network namespace with loopback, Docker bridges and a disconnected dummy device for the single TEST-NET-1 probe. There is no external NIC or default route. The namespace uses the filter policy below without the VM management exceptions. A nonzero forward drop counter, matching image identities, cleanup and evidence checks are required. The GitHub agent remains outside the namespace.

## Earlier VM policy

A native Ubuntu 24.04.5 ARM64 VM used its own Engine 29.1.3, four CPUs, 5 GiB RAM, no shared folders, no agent or service forwarding, and a private management connection. The only external interface was eth0. The following nftables table records the measured guest policy alongside Docker's normal bridge filtering. The SSH exception is for the VM's private management channel. EventGuard uses no SSH container. **This is evidence for this VM only.** Blind application elsewhere could disconnect a machine or allow unintended traffic. Revalidate interfaces, source addresses, actual ephemeral range, Docker rules and management access on each worker.

```nft
table inet eventguard {
 chain output {
  type filter hook output priority -10; policy drop;
  oifname { "lo", "docker0" } accept
  oifname "br-*" accept
  oifname "eth0" tcp sport 22 ct state established accept
  counter reject
 }
 chain input {
  type filter hook input priority -10; policy drop;
  iifname "lo" accept
  iifname "eth0" ip saddr 192.168.5.2 tcp dport 22 accept
  iifname "br-*" ip daddr != 127.0.0.0/8 tcp dport 32768-60999 accept
  ct state established,related accept
  counter drop
 }
 chain forward {
  type filter hook forward priority -10; policy drop;
  iifname "br-*" oifname "br-*" accept
  counter drop
 }
}
```

## Evidence and limits

* The [guard](../../eventguard-junit/src/main/java/io/github/eventguard/LocalDocker.java) rejects remote daemon schemes and non-loopback mapped hosts. Before shared fixture setup it checks that the session reaper is the sole running container. A second check while an owned sentinel was alive refused setup without stopping it. This is a snapshot after Testcontainers starts its helper. Only dedicated provisioning excludes stopped resources, proxies and concurrent users.
* The application joins a new bridge without host networking, socket or published ports. On Linux the coordinator binds the private IPv4 address verified against both the session network's IPAM gateway and local br- interface. On Desktop it binds 127.0.0.1 with host-gateway routing. Both retain the host.testcontainers.internal URL, test profile, per-incarnation authentication, offset correlation, time bounds and ownership checks. No wildcard checkpoint bind or SSH helper is needed.
* The [Testcontainers provider](../../eventguard-junit/src/main/java/io/github/eventguard/ReaperPolicy.java) applies limits to the pinned Ryuk image after the driver opts in. Testcontainers 2.0.5 reads the privileged flag separately. The driver rejects missing or conflicting configuration and verifies Docker's reported limits and single loopback binding. Other test initializers must not start Testcontainers first. The provider cannot protect a previously started helper. User image substitutions and daemon configuration still require operator review.
* In the Linux probe the checkpoint accepted TCP. An application on its private bridge could not connect to Ryuk directly or through the gateway. Outbound connection attempts to reserved 192.0.2.1 were rejected on the worker and timed out in the application with three forwarded packets dropped. No production service was contacted. Off-worker exclusion follows from the private VM, inbound policy and loopback bindings. No independent external penetration test was conducted.
* Desktop allowed a TCP connection from a test container via host-gateway to the mapped Ryuk port despite the loopback binding. No filter commands were sent. A separate bridge alone cannot guarantee this separation. See [Docker published port behavior](https://docs.docker.com/engine/network/port-publishing/).
* Ryuk uses an unauthenticated local filter channel and a read-write Docker socket. The privilege flag is false, and the process still has [daemon authority](https://docs.docker.com/engine/security/). Limits of 128 MiB memory with swap total set to the same value, 0.5 CPU and 64 PIDs reduce resource impact. They cannot authenticate senders or prevent misuse by a local administrator. External worker expiry remains necessary for daemon failure.
