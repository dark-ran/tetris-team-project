#!/usr/bin/env python3
"""Record game PING/PONG round trips while forwarding one LAN connection.

This measures application heartbeat RTT at the proxy, not key-to-pixel latency.
Bind only the selected local interface. The game protocol is passed through unchanged.
"""
import argparse
import csv
import select
import socket
import struct
import time
from pathlib import Path

MAGIC = b"TLAN\x02"
PING, PONG = 7, 8
MAX_FRAME = 4096


class FrameReader:
    def __init__(self):
        self.buffer = bytearray()
        self.handshake = False

    def add(self, data):
        self.buffer.extend(data)
        if not self.handshake:
            if len(self.buffer) < len(MAGIC):
                return []
            if bytes(self.buffer[:5]) != MAGIC:
                raise ValueError("Unexpected game protocol or version")
            del self.buffer[:5]
            self.handshake = True
        frames = []
        while len(self.buffer) >= 2:
            length = int.from_bytes(self.buffer[:2], "big")
            if not 1 <= length <= MAX_FRAME:
                raise ValueError("Invalid game frame length")
            if len(self.buffer) < length + 2:
                break
            frames.append(bytes(self.buffer[2:2 + length]))
            del self.buffer[:2 + length]
        return frames


def endpoint(value):
    address, separator, port = value.rpartition(":")
    if not separator or not address:
        raise argparse.ArgumentTypeError("Use IPv4:port")
    try:
        socket.inet_pton(socket.AF_INET, address)
        number = int(port)
        if not 1 <= number <= 65535:
            raise ValueError()
    except (ValueError, OSError) as error:
        raise argparse.ArgumentTypeError("Use a valid IPv4 address and port") from error
    return address, number


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--listen", required=True, type=endpoint, help="local proxy IPv4:port")
    parser.add_argument("--target", required=True, type=endpoint, help="game server IPv4:port")
    parser.add_argument("--initiator", choices=("client", "server"), required=True,
                        help="which game peer is local to this proxy")
    parser.add_argument("--output", required=True, type=Path, help="CSV path for RTT samples")
    args = parser.parse_args()
    if args.listen[0] == "0.0.0.0":
        parser.error("Select a specific local interface")

    pending = {}
    readers = {"client": FrameReader(), "server": FrameReader()}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("x", newline="", encoding="utf-8") as output, \
            socket.socket(socket.AF_INET, socket.SOCK_STREAM) as listener:
        writer = csv.writer(output, lineterminator="\n")
        writer.writerow(["sample", "round_trip_ms"])
        output.flush()
        listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        listener.bind(args.listen)
        listener.listen(1)
        print("Waiting for one game connection", flush=True)
        with listener.accept()[0] as client, socket.create_connection(args.target, timeout=5) as server:
            client.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            server.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            server.settimeout(None)
            peers = {client: (server, "client"), server: (client, "server")}
            print("Connected; recording local game heartbeat RTT", flush=True)
            count = 0
            while True:
                for source in select.select(list(peers), [], [])[0]:
                    target, origin = peers[source]
                    data = source.recv(8192)
                    if not data:
                        print(f"Connection closed; recorded {count} samples", flush=True)
                        return
                    now = time.perf_counter_ns()
                    frames = readers[origin].add(data)
                    for frame in frames:
                        if len(frame) != 9 or frame[0] not in (PING, PONG):
                            continue
                        stamp = struct.unpack(">q", frame[1:])[0]
                        if frame[0] == PING and origin == args.initiator:
                            pending[stamp] = now
                        elif frame[0] == PONG and origin != args.initiator and stamp in pending:
                            count += 1
                            elapsed_ms = (now - pending.pop(stamp)) / 1_000_000
                            writer.writerow([count, f"{elapsed_ms:.3f}"])
                            output.flush()
                            if count % 10 == 0:
                                print(f"Recorded {count} samples", flush=True)
                    target.sendall(data)


if __name__ == "__main__":
    main()
