# Bundled device database

DeviceAlert ships a small offline database that guesses what a nearby device is when it does not broadcast a name. It never goes online and nothing about your devices is sent anywhere.

## What it contains (`app/src/main/assets/devicedb/`)

| File | Content | Source |
|---|---|---|
| `oui.bin` | About 54,000 vendor address ranges (IEEE MA-L, MA-M and MA-S) | IEEE Registration Authority, via npm `oui-data` |
| `companies.tsv` | Bluetooth company ids (the id inside manufacturer data) | Bluetooth SIG numbers, via PyPI `bluetooth-numbers` |
| `services.tsv` | Service UUID names | same |
| `fingerprints.tsv` | Hand-written rules: advertisement payloads, service UUIDs, vendor keywords, advertised names | this project |
| `meta.txt` | Counts, build date and sources, shown in Settings | generated |

Licenses and attribution: `THIRD_PARTY_NOTICES.md`.

## How a guess is made

1. **Address.** Real IEEE addresses have both low bits of the first byte clear. If either is set, or the address is not in the registry, it is treated as randomized and no vendor is read from it (many phones, earbuds and trackers randomize). Otherwise the registered vendor is used.
2. **Advertisement data.** The Bluetooth company id in manufacturer data names the maker even when the address is random. Rules recognise some payloads, for example Apple's Find My, AirPods and iBeacon messages, and services such as Tile and Eddystone.
3. **Rules.** In order of strength: address prefix, advertisement payload, company id, service UUID, advertised name, vendor keyword. The first match sets the type and model. Each rule is marked *known* (the protocol or product is unambiguous) or *likely* (a reasonable inference, for example "Garmin makes watches and bike sensors").

The result is shown on the Home list (in cyan when the device sends no name) and in the details sheet with the clues behind it. **It is a best guess and does not prove what or who a device is.** Apple, Samsung and similar vendors make many kinds of device, so they usually give a vendor but no type.

## Adding your own rules

Edit `fingerprints.tsv` (tab separated: `kind`, `pattern`, `type`, `model`, `H` or `L`). Kinds: `company_data` (`004c:12` is company id plus the first hex bytes of the data), `company`, `service` (16-bit hex or full UUID, lower case), `oui` (6, 7 or 9 hex digits), `vendor` (lower-case text found in the vendor or company name), `name` (lower-case text found in the advertised name). Rebuild the app; no code changes are needed.

## Rebuilding the registry files

```
npm pack oui-data && tar xzf oui-data-*.tgz -C /tmp/oui
pip download bluetooth-numbers --no-deps -d /tmp/bn && unzip /tmp/bn/*.whl -d /tmp/bn/x
python3 tools/build_devicedb.py --oui /tmp/oui/package/index.json --bn /tmp/bn/x/bluetooth_numbers
```

`oui.bin` format (big endian): `DOUI`, version 1, name count, name offsets, name bytes, then three sorted tables (24, 28, 36 bit prefixes) of count, 64-bit keys and name indexes. Lookup takes the longest match.
