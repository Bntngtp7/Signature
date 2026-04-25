!pip install pypdf reportlab python-docx
import random
import string
import hashlib
from pypdf import PdfReader, PdfWriter

# ================== PARAMETER RING ==================
n = 257
g = 3

# ================== UTIL ==================
def random_key(length=12):
    chars = string.ascii_uppercase + string.digits
    return ''.join(random.choice(chars) for _ in range(length))

def key_to_number(k):
    return sum(ord(c) for c in k) % n

def hash_file_raw(path):
    with open(path, "rb") as f:
        return int(hashlib.sha256(f.read()).hexdigest(), 16) % n

def base36(num):
    chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    out = ""
    while num:
        num, r = divmod(num, 36)
        out = chars[r] + out
    return out or "0"

# ================== KEY GENERATION ==================
def generate_pub(priv):
    return base36(pow(g, key_to_number(priv), n))

# ================== SIGN (NON VISUAL) ==================
def sign_pdf(path, signers, priv):
    h = hash_file_raw(path)
    s = (h * key_to_number(priv)) % n

    reader = PdfReader(path)
    writer = PdfWriter()

    for page in reader.pages:
        writer.add_page(page)

    # ================== METADATA TTE ==================
    writer.add_metadata({
        "/Hash": str(h),
        "/Signature": str(s),
        "/Signers": "; ".join(
            f'{x["nama"]} ({x["nim"]}) posisi {x["posisi"]}'
            for x in signers
        )
    })
    # ================================================

    out = path.replace(".pdf", "_signed.pdf")
    with open(out, "wb") as f:
        writer.write(f)

    return out

# ================== VERIFY ==================
def verify_pdf(path, priv):
    reader = PdfReader(path)
    meta = reader.metadata

    h = meta.get("/Hash")
    s = meta.get("/Signature")
    signers = meta.get("/Signers")

    if not (h and s):
        return False, None

    h = int(h)
    s = int(s)

    check = (h * key_to_number(priv)) % n
    return check == s, signers

# ================== PROGRAM ==================
print("=== RING ELECTRONIC SIGNATURE SYSTEM (NON VISUAL) ===")

while True:
    print("\n1. Buat TTD Elektronik")
    print("2. Verifikasi TTD")
    print("0. Keluar")

    menu = input("Pilih menu: ")

    if menu == "1":
        path = input("Path file PDF: ")

        print("\nJumlah Penanda Tangan:")
        print("1. Satu")
        print("2. Dua")
        print("3. Tiga")
        jumlah = int(input("Pilih (1-3): "))

        posisi_dipilih = []

        if jumlah == 1:
            print("\nPilih posisi:")
            print("1. Kiri")
            print("2. Tengah")
            print("3. Kanan")
            posisi_dipilih = [int(input("Pilih (1-3): "))]

        elif jumlah == 2:
            print("\nKombinasi posisi:")
            print("1. Kiri & Tengah")
            print("2. Kiri & Kanan")
            print("3. Tengah & Kanan")
            combo = int(input("Pilih (1-3): "))
            posisi_dipilih = [[1, 2], [1, 3], [2, 3]][combo - 1]

        elif jumlah == 3:
            posisi_dipilih = [1, 2, 3]

        signers = []
        priv = random_key()

        print("\nMasukkan data penanda tangan:")
        for i, pos in enumerate(posisi_dipilih, 1):
            print(f"\nPenanda Tangan {i} (Posisi {pos})")
            nama = input("Nama        : ")
            nim  = input("Nomor Induk : ")

            signers.append({
                "nama": nama,
                "nim": nim,
                "posisi": pos
            })

        out = sign_pdf(path, signers, priv)

        print("\nFILE DITANDATANGANI (NON VISUAL)")
        print("Output      :", out)
        print("PRIVATE KEY :", priv)

    elif menu == "2":
        path = input("Path file PDF bertanda tangan: ")
        priv = input("Masukkan private key: ")

        ok, signers = verify_pdf(path, priv)
        if ok:
            print("\nTERVERIFIKASI")
            print("Penanda tangan:", signers)
        else:
            print("\nKUNCI SALAH / FILE TELAH DIMODIFIKASI")

    elif menu == "0":
        break
