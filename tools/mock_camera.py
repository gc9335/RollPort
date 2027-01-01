"""Local PTP/IP fixture for RollPort. Only binds to the host loopback interface.

python tools/mock_camera.py <folder with JPEG/NEF photos>
Use --interrupt-once DSC_0001.NEF to test a failed RAW transfer and a clean reconnect.
Optional tiny JPEGs: <folder>/thumbs/<original stem>.jpg
The Android emulator can reach the host at 10.0.2.2. No physical camera required.
"""
import argparse
import socket
import struct
import time
from pathlib import Path


def exact(sock, count):
    data = bytearray()
    while len(data) < count:
        piece = sock.recv(count - len(data))
        if not piece:
            raise EOFError
        data.extend(piece)
    return data


def packet(sock):
    size, kind = struct.unpack("<II", exact(sock, 8))
    if not 8 <= size <= 4096:
        raise ValueError("bad request size")
    return kind, exact(sock, size - 8)


def emit(sock, kind, payload=b""):
    sock.sendall(struct.pack("<II", 8 + len(payload), kind) + payload)


def string(value):
    raw = (value + "\0").encode("utf-16-le")
    return bytes([len(raw) // 2]) + raw


def array(code, values):
    return struct.pack("<I" + code * len(values), len(values), *values)


def device_info(options):
    ops = [0x1001, 0x1002, 0x1003]
    if options.pair:
        ops.extend([0x952b, 0x935a])
    else:
        ops.extend([0x1004, 0x1007, 0x1008, 0x1009, 0x100a, 0x101b])
        if getattr(options, "sta_media", False):
            ops.extend([0x9421, 0x9431])
        if options.previews:
            ops.extend([0x920f, 0x90c4])
    return (struct.pack("<HIH", 100, 10, 100) + string("RollPort test") +
            struct.pack("<H", 0) + array("H", ops) + bytes(16) +
            string("NIKON CORPORATION") + string(options.model) +
            string("1.0") + string("EMULATOR"))


def object_info(path):
    raw = path.suffix.lower() in (".nef", ".nrw")
    info = bytearray(52)
    struct.pack_into("<IHHI", info, 0, 0x10001, 0x3800 if raw else 0x3801, 0,
                     path.stat().st_size)
    stamp = time.strftime("%Y%m%dT%H%M%S", time.localtime(path.stat().st_mtime))
    try:
        from PIL import Image
        with Image.open(path) as image:
            if not raw:
                struct.pack_into("<II", info, 26, *image.size)
            taken = image.getexif().get_ifd(34665).get(36867)
            if taken:
                stamp = time.strftime("%Y%m%dT%H%M%S", time.strptime(taken, "%Y:%m:%d %H:%M:%S"))
        if raw:
            # NEF's first TIFF directory often describes only a 160x120 thumbnail.
            import tifffile
            with tifffile.TiffFile(path) as image:
                pages = image.pages[0].pages or []
                sizes = [(p.imagewidth, p.imagelength) for p in pages if 513 in p.tags]
                if sizes:
                    struct.pack_into("<II", info, 26, *max(sizes))
    except (ImportError, OSError, ValueError):
        pass
    return info + string(path.name) + string(stamp) + string(stamp) + bytes(1)


def catalogue(folder, sta_media=False):
    files = sorted((p for p in folder.iterdir() if p.is_file() and
                    p.suffix.lower() in (".jpg", ".jpeg", ".nef", ".nrw")),
                   key=lambda p: (p.stat().st_mtime, p.name))
    if not sta_media:
        return dict(enumerate(files, start=1))
    # Alternate the two Nikon ranges so no client can assume 09 is always the JPEG.
    numbers = {}
    entries = {}
    for path in files:
        index = numbers.setdefault(path.stem.lower(), len(numbers) + 1)
        raw = path.suffix.lower() in (".nef", ".nrw")
        group = 0x09 if raw == bool(index % 2) else 0x29
        entries[(group << 24) | index] = path
    return entries


def serve(listener, cmd, photos, options):
    cmd.settimeout(60)
    cmd.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    kind, request = packet(cmd)
    if kind != 1 or len(request) < 22 or request[-4:] != struct.pack("<I", 65536):
        raise ValueError("InitCommandRequest")
    emit(cmd, 2, struct.pack("<I", 37) + bytes(range(16)) +
         "Nikon Test\0".encode("utf-16-le") + struct.pack("<I", 65536))
    listener.settimeout(7)
    try:
        events, _ = listener.accept()
    finally:
        listener.settimeout(None)
    with events:
        events.settimeout(7)
        if packet(events) != (3, struct.pack("<I", 37)):
            raise ValueError("InitEventRequest")
        emit(events, 4)
        emit(events, 13)
        if packet(events) != (14, b""):
            raise ValueError("event Pong")
        expected = 0
        while True:
            kind, data = packet(cmd)
            phase, op, tx = struct.unpack_from("<IHI", data)
            if kind != 6 or phase != 1 or tx != expected:
                raise ValueError("command frame")
            expected += 1
            args = struct.unpack_from("<" + "I" * ((len(data) - 10) // 4), data, 10)
            print(f"tx {tx}  0x{op:04x} {args}", flush=True)
            rc, value = 0x2001, None
            if op == 0x1002:
                if args != (1,):
                    rc = 0x201d
            elif op == 0x1001:
                value = device_info(options)
            elif op == 0x952b and options.pair:
                value = struct.pack("<I4B", 4, 0, 2, 0, 8)
            elif op == 0x935a and options.pair and args == (0x2001,):
                options.pair = False
            elif options.pair:
                rc = 0x200f
            elif op in (0x920f, 0x90c4) and options.previews and args[0] in photos:
                source = photos[args[0]]
                preview = source.parent / ("fhd" if op == 0x920f else "medium") / (source.stem + ".jpg")
                if preview.is_file():
                    value = preview.read_bytes()
                elif source.suffix.lower() in (".jpg", ".jpeg") and source.stat().st_size <= 2 * 1024**2:
                    value = source.read_bytes()
                else:
                    rc = 0x2010
            elif op == 0x1004:
                value = array("I", [0x10001])
            elif op == 0x1007:
                if options.live_index:
                    photos = catalogue(options.folder, getattr(options, "sta_media", False))
                value = array("I", list(photos))
            elif getattr(options, "sta_media", False) and op in (0x1008, 0x1009, 0x100a, 0x101b):
                rc = 0x200f
            elif getattr(options, "sta_media", False) and op in (0x9421, 0x9431):
                if not args or args[0] not in photos:
                    rc = 0x2009
                elif op == 0x9421 and len(args) == 1:
                    value = struct.pack("<Q", photos[args[0]].stat().st_size)
                elif op == 0x9431 and len(args) == 5 and args[2] == args[4] == 0 and 0 < args[3] <= 8 * 1024**2:
                    with photos[args[0]].open("rb") as src:
                        src.seek(args[1])
                        value = src.read(args[3])
                else:
                    rc = 0x201d
            elif op in (0x1008, 0x1009, 0x100a, 0x101b) and args[0] in photos:
                path = photos[args[0]]
                if op == 0x1008:
                    if options.info_delay:
                        time.sleep(options.info_delay / 1000)
                    value = object_info(path)
                elif op == 0x101b:
                    with path.open("rb") as src:
                        src.seek(args[1])
                        value = src.read(min(args[2], 8 * 1024**2))
                elif op == 0x100a:
                    thumb = path.parent / "thumbs" / (path.stem + ".jpg")
                    if thumb.exists():
                        value = thumb.read_bytes()
                    elif path.suffix.lower() in (".jpg", ".jpeg") and path.stat().st_size <= 4 * 1024**2:
                        value = path.read_bytes()
                    else:
                        rc = 0x2010
                else:
                    value = path.read_bytes()
            else:
                rc = 0x2005
            if value is not None:
                emit(cmd, 9, struct.pack("<IQ", tx, len(value)))
                for start in range(0, len(value), 65536):
                    piece = value[start:start + 65536]
                    if op in (0x1009, 0x101b, 0x9431):
                        target = getattr(options, "interrupt_once", None)
                        if target and start >= 131072 and photos[args[0]].name.casefold() == target.casefold():
                            options.interrupt_once = None
                            print(f"intentional interruption: {target} at {start} bytes", flush=True)
                            return
                        if options.interrupt and start >= 65536:
                            print("intentional interruption", flush=True)
                            return
                        if options.delay:
                            time.sleep(options.delay / 1000)
                    emit(cmd, 12 if start + len(piece) == len(value) else 10, struct.pack("<I", tx) + piece)
            emit(cmd, 7, struct.pack("<HI", rc, tx))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--model", default="NIKON Z 30 · TEST", help="PTP device model to report, e.g. NIKON Z6_3")
    parser.add_argument("--delay", type=int, default=0, help="milliseconds per 64 KiB of object data")
    parser.add_argument("--interrupt", action="store_true", help="cut downloads short")
    parser.add_argument("--interrupt-once", metavar="FILE", help="drop one named file once after 128 KiB")
    parser.add_argument("--pair", action="store_true", help="require test STA registration (code 0208)")
    parser.add_argument("--sta-media", action="store_true", help="simulate Nikon's PC-mode directory and partial reads")
    parser.add_argument("--previews", action="store_true", help="advertise Nikon FHD and medium preview commands")
    parser.add_argument("--live-index", action="store_true", help="refresh handles when files are added")
    parser.add_argument("--info-delay", type=int, default=0, help="milliseconds per metadata request")
    options = parser.parse_args()
    if not 0 < len(options.model.encode("utf-16-le")) <= 252:
        parser.error("expected a non-empty model of at most 126 UTF-16 units")
    photos = catalogue(options.folder, options.sta_media)
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 15740))
        listener.listen(2)
        print(f"127.0.0.1:15740 · {len(photos)} test objects", flush=True)
        while True:
            cmd, _ = listener.accept()
            with cmd:
                try:
                    serve(listener, cmd, photos, options)
                except (EOFError, OSError, ValueError, struct.error) as e:
                    print("closed:", repr(e), flush=True)
