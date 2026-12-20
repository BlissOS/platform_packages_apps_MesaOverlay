/*
 * Copyright (C) 2026 BlissLabs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * mesa_overlay_daemon.c
 * Daemon to read /proc/stat and serve it via an abstract Unix domain socket.
 * Useful on Android where /proc/stat is locked down for untrusted apps.
 */
#include <errno.h>
#include <inttypes.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

static uint64_t get_cpu_times(uint64_t *idle_time) {
    FILE *f = fopen("/proc/stat", "r");
    if (!f) return 0;

    char buffer[256];
    if (!fgets(buffer, sizeof(buffer), f)) {
        fclose(f);
        return 0;
    }
    fclose(f);

    uint64_t user = 0, nice = 0, system = 0, idle = 0;
    uint64_t iowait = 0, irq = 0, softirq = 0, steal = 0;
    if (sscanf(buffer,
               "cpu %" PRIu64 " %" PRIu64 " %" PRIu64 " %" PRIu64
               " %" PRIu64 " %" PRIu64 " %" PRIu64 " %" PRIu64,
               &user, &nice, &system, &idle, &iowait, &irq, &softirq, &steal) < 8) {
        return 0;
    }

    *idle_time = idle + iowait;
    return user + nice + system + idle + iowait + irq + softirq + steal;
}

int main(void) {
    signal(SIGPIPE, SIG_IGN);

    int server_fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (server_fd < 0) {
        perror("socket");
        return 1;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    static const char socket_name[] = "mesa_overlay_stat";
    memcpy(&addr.sun_path[1], socket_name, sizeof(socket_name) - 1);

    socklen_t addr_len = (socklen_t)(sizeof(sa_family_t) + 1 + sizeof(socket_name) - 1);
    if (bind(server_fd, (struct sockaddr *)&addr, addr_len) < 0) {
        perror("bind");
        close(server_fd);
        return 1;
    }

    if (listen(server_fd, 5) < 0) {
        perror("listen");
        close(server_fd);
        return 1;
    }

    printf("mesa_overlay_daemon listening on abstract socket '@%s'\n", socket_name);

    while (1) {
        int client_fd = accept(server_fd, NULL, NULL);
        if (client_fd < 0) {
            if (errno == EINTR || errno == ECONNABORTED || errno == EAGAIN || errno == EWOULDBLOCK) {
                continue;
            }
            perror("accept");
            break;
        }

        uint64_t idle = 0;
        uint64_t total = get_cpu_times(&idle);
        char buf[64];
        int len = snprintf(buf, sizeof(buf), "%" PRIu64 " %" PRIu64 "\n", total, idle);
        if (len > 0 && (size_t)len < sizeof(buf)) {
            (void)send(client_fd, buf, (size_t)len, MSG_NOSIGNAL | MSG_DONTWAIT);
        }
        close(client_fd);
    }

    close(server_fd);
    return 1;
}
