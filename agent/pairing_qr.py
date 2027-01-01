"""Local-only QR display. Never writes QR/payload to disk, network, clipboard or logs."""
import base64
import json
import os

def pairing_payload(config):
    # Share only existing pairing fields, never arbitrary config additions.
    payload={key:config[key] for key in ("name","address","port","pin","token")}
    return base64.urlsafe_b64encode(json.dumps(payload,separators=(",",":")).encode("utf-8")).decode("ascii")

def qr_matrix(payload):
    import qrcode
    qr=qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M,box_size=1,border=4)
    qr.add_data(payload)
    qr.make(fit=True)
    return qr.get_matrix()

def show_pairing_qr(config):
    # Window must be opened by a person with a local GUI. No stdout fallback.
    if any(os.environ.get(k) for k in ("SSH_CONNECTION","SSH_CLIENT","SSH_TTY")):
        raise RuntimeError("QR display requires a local graphical session")
    import tkinter as tk
    matrix=qr_matrix(pairing_payload(config))
    root=tk.Tk()
    try:
        root.title("Pocket Commander — Pair PC")
        root.configure(bg="#ffffff")
        size=len(matrix)
        scale=max(3,min(8,(min(root.winfo_screenwidth(),root.winfo_screenheight())-275)//size))
        extent=size*scale
        fingerprint=" ".join(config["pin"].upper()[i:i+8] for i in range(0,64,8))
        tk.Label(root,text=f'{config["name"]}  ·  {config["address"]}:{config["port"]}',font=("TkDefaultFont",14,"bold"),bg="#ffffff",fg="#17171b",wraplength=extent,pady=8).pack()
        tk.Label(root,text="TLS SHA-256:\n"+fingerprint,bg="#ffffff",fg="#17171b",wraplength=extent,pady=4).pack()
        tk.Label(root,text="Scan in Pocket Commander → Add PC → Scan QR",bg="#ffffff",fg="#17171b",padx=12,pady=12,wraplength=extent).pack()
        canvas=tk.Canvas(root,width=extent,height=extent,bg="#ffffff",highlightthickness=0)
        canvas.pack()
        for y,row in enumerate(matrix):
            for x,black in enumerate(row):
                if black:canvas.create_rectangle(x*scale,y*scale,(x+1)*scale,(y+1)*scale,fill="#000000",outline="")
        tk.Label(root,text="Private code — show only to the phone you trust.\nClose when finished (window closes after 2 minutes).",bg="#ffffff",fg="#35353a",wraplength=extent,pady=10).pack()
        tk.Button(root,text="Close",command=root.destroy,padx=16,pady=5).pack(pady=(0,12))
        root.bind("<Escape>",lambda _:root.destroy())
        root.after(120000,root.destroy)
        root.mainloop()
    finally:
        try:root.destroy()
        except tk.TclError:pass
