"""
crash_suppressor.py - Bypasses preinit CPU feature check and preinit atomic flag initialization for ARMv8.0-A CPUs.
"""
import struct
from typing import Tuple, Dict, Any, List, Union

TARGET_CPU_TAIL = bytes.fromhex("e903282a3f010aeae1020054e8033836e8045036")
REPLACEMENT_CPU = bytes.fromhex("190000141f2003d51f2003d51f2003d51f2003d51f2003d51f2003d51f2003d5")

TARGET_ATOMIC_TAIL = bytes.fromhex("290080520801e9f8480000b4c0035fd6")
REPLACEMENT_ATOMIC_TAIL = bytes.fromhex("090140f9080100f9490000b4c0035fd6")


def find_all(data: Union[bytes, bytearray, memoryview], pattern: bytes) -> List[int]:
    matches = []
    pos = 0
    while True:
        pos = data.find(pattern, pos)
        if pos == -1:
            break
        matches.append(pos)
        pos += len(pattern)
    return matches


def _find_cpu_sites(data: Union[bytes, bytearray, memoryview]) -> List[int]:
    sites = []
    for pos in find_all(data, TARGET_CPU_TAIL):
        if pos < 12:
            continue
        w0, w1, w2 = struct.unpack_from("<III", data, pos - 12)
        if (w0 & 0x9F00001F) == 0x90000013 and w1 == 0x5290600A and (w2 & 0xFFC003FF) == 0xF9400268:
            sites.append(pos - 12)
    return sites


def _has_adrp_add_x8(data: Union[bytes, bytearray, memoryview], pos: int) -> bool:
    if pos < 8:
        return False
    w0, w1 = struct.unpack_from("<II", data, pos - 8)
    return (w0 & 0x9F00001F) == 0x90000008 and (w1 & 0xFF8003FF) == 0x91000108


def _find_atomic_sites(data: Union[bytes, bytearray, memoryview], tail: bytes) -> List[int]:
    return [pos for pos in find_all(data, tail) if _has_adrp_add_x8(data, pos)]


def apply(data: bytearray, verify: bool = False, dry_run: bool = False, allow_missing: bool = False) -> Tuple[bool, Dict[str, Any]]:
    raw_cpu = _find_cpu_sites(data)
    repl_cpu = find_all(data, REPLACEMENT_CPU)
    raw_atomic = _find_atomic_sites(data, TARGET_ATOMIC_TAIL)
    repl_atomic = _find_atomic_sites(data, REPLACEMENT_ATOMIC_TAIL)

    info = {
        "name": "failfast_cpu_and_atomic",
        "cpu_raw": [hex(x) for x in raw_cpu],
        "cpu_patched": [hex(x) for x in repl_cpu],
        "atomic_raw": [hex(x) for x in raw_atomic],
        "atomic_patched": [hex(x) for x in repl_atomic]
    }

    cpu_total = len(raw_cpu) + len(repl_cpu)
    atomic_total = len(raw_atomic) + len(repl_atomic)

    if (cpu_total == 0 or atomic_total == 0):
        if allow_missing:
            info["status"] = "skipped_missing"
            return True, info
        info["status"] = "missing_signature"
        return False, info

    if verify:
        v_ok = (len(raw_cpu) == 0 and len(repl_cpu) == 1 and len(raw_atomic) == 0 and len(repl_atomic) >= 1)
        info["status"] = "verified" if v_ok else "unverified"
        return v_ok, info

    if len(raw_cpu) == 0 and len(raw_atomic) == 0:
        info["status"] = "already_patched"
        return True, info

    if not dry_run:
        for pos in raw_cpu:
            data[pos:pos + len(REPLACEMENT_CPU)] = REPLACEMENT_CPU
        for pos in raw_atomic:
            data[pos:pos + len(REPLACEMENT_ATOMIC_TAIL)] = REPLACEMENT_ATOMIC_TAIL
        info["status"] = "patched"
    else:
        info["status"] = "dry_run"

    return True, info
