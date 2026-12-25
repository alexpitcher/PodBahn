"""Stand-in for hidapi. Never touches USB."""


def enumerate(vendor, product):
    return [{"path": b"fake"}]


class device:
    def open_path(self, path):
        self.pending = []

    def get_report_descriptor(self):
        return list(bytes.fromhex("85017508953f8102953f9102"))

    def write(self, data):
        return len(data)

    def read(self, size, timeout):
        return []

    def close(self):
        pass
