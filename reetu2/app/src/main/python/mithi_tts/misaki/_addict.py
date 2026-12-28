"""The part of the addict package misaki's MToken uses: a dict with attribute access."""


class Dict(dict):
    def __getattr__(self, key):
        if key.startswith("__"):
            raise AttributeError(key)
        if key not in self:
            return Dict()
        return self[key]

    def __setattr__(self, key, value):
        self[key] = value

    def __delattr__(self, key):
        del self[key]
