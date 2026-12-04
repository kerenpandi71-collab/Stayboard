#!/usr/bin/env python3
"""
Membangun app/src/main/assets/dict.tsv dari daftar frekuensi kata FrequencyWords
(https://github.com/hermitdave/FrequencyWords, MIT, sumber OpenSubtitles 2018).

Format keluaran: "kata<TAB>skor" per baris, skor = frekuensi per sejuta kata
(bahasa Inggris diberi bobot 0.6 karena pengguna utama berbahasa Indonesia).

Pakai:  python3 tools/build_dict.py id_50k.txt en_50k.txt
"""
import re
import sys

ID_LIMIT = 40000
EN_LIMIT = 25000
EN_WEIGHT = 0.6

EN_FRAGMENTS = {
    "don", "t", "s", "m", "ll", "re", "ve", "d", "didn", "doesn", "isn", "wasn", "couldn", "wouldn",
    "shouldn", "aren", "ain", "haven", "hasn", "weren", "hadn", "mustn", "needn",
}
EN_CONTRACTIONS = {
    "don't": 3000, "i'm": 3000, "it's": 2500, "that's": 1500, "can't": 1200, "didn't": 900,
    "you're": 900, "i'll": 700, "what's": 700, "let's": 600, "doesn't": 500, "there's": 400,
    "isn't": 400, "won't": 400, "i've": 400, "he's": 400, "she's": 300, "we're": 300, "they're": 250,
    "wasn't": 250, "you'll": 200, "i'd": 200, "couldn't": 150, "wouldn't": 150, "aren't": 120,
    "shouldn't": 60, "haven't": 150, "you've": 100, "we'll": 100,
}
# Kata gaul & singkatan chat yang jarang muncul di subtitle, supaya tidak "dikoreksi".
ID_EXTRA = """
wkwk wkwkwk wkwkwkwk awokawok otw anjir anjay anjrit gais mantul gabut mager baper santuy kuy jir njir
ngab kepo gaje alay gmn udh blm sdh lgi tdk krn jd jgn bnyk skrg bsk kmrn sbtr tp trs trus ntar ntr
dlu dulu gws gwe gua elu lu lo loe ane ente cuy cuk coy bestie bestai gemoy gemes gemesin halu sabi
bucin pansos japri gercep mabar nolep pewe receh salfok gercep spill cmiiw tbl btw fyi asap otewe
yaudah yaudahlah yasudah gapapa gpp gakpapa nggakpapa makasi makasih mksh thx tq ty okey oke okay sip
siap mantap mantab mantep keren kece asik asyik seru rame ngakak ngantuk laper capek cape gabisa gbs
gausah gaada gatau gatahu gamau gajadi gajelas emg emang emang bener bnr bgt bngt bgtt pake pakai
nyari nyampe nyampai nanya nunggu nungguin ngapain ngapa ngomong ngobrol ngopi nongkrong nonton
balesin bales chat chatan wa whatsapp ig instagram tiktok youtube grab gojek shopee tokped tokopedia
dm story posting upload download link login logout password email hp handphone laptop wifi kuota
pulsa ongkir cod transfer tf rekening saldo gaji gajian thr
"""

WORD = re.compile(r"^[a-z][a-z'\-]*$")


def read(path, limit, skip=()):
    rows = []
    for line in open(path, encoding="utf-8"):
        parts = line.split()
        if len(parts) != 2:
            continue
        w, c = parts[0].lower(), int(parts[1])
        if not WORD.match(w) or w in skip:
            continue
        rows.append((w, c))
        if len(rows) >= limit:
            break
    total = sum(c for _, c in rows) or 1
    return {w: c * 1_000_000 / total for w, c in rows}


def main(id_path, en_path, out="app/src/main/assets/dict.tsv"):
    ids = read(id_path, ID_LIMIT)
    ens = read(en_path, EN_LIMIT, EN_FRAGMENTS)
    total_en = 1_000_000
    for w, per_million in EN_CONTRACTIONS.items():
        ens[w] = per_million
    merged = {}
    for w, s in ids.items():
        merged[w] = s
    for w in ID_EXTRA.split():
        merged[w] = max(merged.get(w, 0), 30.0)
    for w, s in ens.items():
        merged[w] = max(merged.get(w, 0), s * EN_WEIGHT)
    single_ok = {"a", "i"}
    rows = [(w, s) for w, s in merged.items() if len(w) > 1 or w in single_ok]
    rows.sort(key=lambda r: -r[1])
    with open(out, "w", encoding="utf-8") as f:
        for w, s in rows:
            f.write(f"{w}\t{max(1, round(s * 10))}\n")
    print(f"{len(rows)} kata ditulis ke {out}")


if __name__ == "__main__":
    main(*sys.argv[1:3])
