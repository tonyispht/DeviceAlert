# Third-party notices

## Realtek Bluetooth firmware (RTL8761BU)

`app/src/main/assets/rtl_bt/rtl8761bu_fw.bin` and `rtl8761bu_config.bin` are firmware files for Realtek RTL8761BU Bluetooth adapters (for example the TP-Link UB500). The app sends them to such an adapter when it is plugged in; the adapter does not keep them. They come from the linux-firmware project (https://git.kernel.org/pub/scm/linux/kernel/git/firmware/linux-firmware.git, `rtl_bt/`), copyright Realtek Semiconductor Corporation. The linux-firmware WHENCE file lists them as "Redistributable. See LICENCE.rtlwifi_firmware.txt for details."

SHA-256 of the bundled files:

```
1d7a9597349ad89344fa16c1913d3e39e9a12e966e417ca16871bc79bbe59edb  rtl8761bu_fw.bin
6c28a3f07c6a30ed208c4b64862a23f02b7d93543ea980edd24df16bab45095f  rtl8761bu_config.bin
```

The device database in `app/src/main/assets/devicedb/` is built from the sources below (see docs/DEVICE_DATABASE.md).

## IEEE Registration Authority OUI registry

Vendor address assignments are public data published by the IEEE Registration Authority. They reached this project through the npm package `oui-data`, whose own license follows.

```
Copyright (c) silverwind
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

## Bluetooth SIG assigned numbers

Company and service names come from the Bluetooth SIG assigned numbers via the PyPI package `bluetooth-numbers` (MIT) and the Nordic Semiconductor Bluetooth Numbers Database (MIT, https://github.com/NordicSemiconductor/bluetooth-numbers-database). The package license follows.

```
The MIT License (MIT)

Copyright (c) 2022 Koen Vervloesem

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
