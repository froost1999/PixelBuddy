"""mDNS advertising so the phone finds the PC without typing an IP. Needs 'zeroconf'."""
from __future__ import annotations

import re
import socket
from typing import Dict, Optional

SERVICE_TYPE = "_pixelbuddy._tcp.local."


def instance_name(host: str) -> str:
    clean = re.sub(r"[^A-Za-z0-9 -]", "", host).strip() or "PC"
    return clean[:40]


def txt_properties(name: str, tls: bool) -> Dict[str, str]:
    return {"v": "2", "tls": "1" if tls else "0", "name": instance_name(name)}


class Advertiser:
    def __init__(self):
        self._azc = None
        self._info = None

    async def start(self, ip: str, port: int, name: str, tls: bool) -> Optional[str]:
        """Returns None on success, or a short reason why discovery is off."""
        try:
            from zeroconf import IPVersion, ServiceInfo
            from zeroconf.asyncio import AsyncZeroconf
        except ImportError:
            return "install 'zeroconf' for auto-discovery"
        inst = instance_name(name)
        self._info = ServiceInfo(
            SERVICE_TYPE, f"{inst}.{SERVICE_TYPE}",
            addresses=[socket.inet_aton(ip)], port=port,
            properties=txt_properties(name, tls),
            server=f"{inst.replace(' ', '-').lower()}-buddy.local.",
        )
        try:
            self._azc = AsyncZeroconf(ip_version=IPVersion.V4Only)
            await self._azc.async_register_service(self._info)
        except Exception as e:  # e.g. name clash or no multicast on this network
            self._azc = None
            return f"mDNS failed: {e}"
        return None

    async def stop(self) -> None:
        if self._azc and self._info:
            try:
                await self._azc.async_unregister_service(self._info)
            finally:
                await self._azc.async_close()
        self._azc = None
