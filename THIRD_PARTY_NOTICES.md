# Third-party notices

## arduinaap

Ported portions of the short iAP frame encoder and advanced remote command mapping from [finsprings/arduinaap](https://github.com/finsprings/arduinaap), files iPodSerial.cpp, AdvancedRemote.cpp and AdvancedRemote.h (David Findlay, 2009). The original notice is preserved in Iap.java. The Android UI, simulator and session implementation are PodBahn code. No pyPodControl code is included.

~~~text
Copyright (c) 2009 David Findlay
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:
   - Redistributions of source code must retain the above copyright notice,
     this list of conditions and the following disclaimer.
   - Redistributions in binary form must reproduce the above copyright
     notice, this list of conditions and the following disclaimer in the
     documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
POSSIBILITY OF SUCH DAMAGE.
~~~

## oandrew/ipod

HID link-control fragmentation and USB packet framing adapted from [oandrew/ipod at 3762132](https://github.com/oandrew/ipod/tree/3762132cc9ad94c5301dddb9365a923350e0020f), `hid/hid.go`, `hid/report_def.go`, `packet.go`. The device-side library is not embedded; the host-side adapter is a Java port with bounded validation. No preset hardware report IDs are assumed.

~~~text
MIT License

Copyright (c) 2021 Andrew Onyshchuk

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
~~~

## Gradle wrapper (build tooling only)

Unmodified wrapper launch scripts and JAR from [Gradle v8.10.2](https://github.com/gradle/gradle/tree/v8.10.2), Apache-2.0; license in `licenses/gradle-LICENSE.txt`. The wrapper JAR SHA-256 matches the published 8.10.2 checksum. The distribution URL and checksum pin the stable 8.10.2 binary.


## Arimo

Unmodified Arimo variable font from https://github.com/google/fonts/tree/main/ofl/arimo (Git blob 428b8cb4539e4910832f64384b53ae73de91e423). SIL Open Font License 1.1, included in app/src/main/assets/arimo-OFL.txt.
