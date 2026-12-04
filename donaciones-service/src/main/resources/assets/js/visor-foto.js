const visorFoto = document.getElementById("visor-foto");

if (typeof visorFoto?.showModal === "function") {
    const imagen = visorFoto.querySelector("img");
    const error = visorFoto.querySelector(".visor-foto-error");
    let enlaceActivo;

    document.addEventListener("click", (evento) => {
        const enlace = evento.target.closest(".foto-enlace");
        if (!enlace || evento.defaultPrevented || evento.ctrlKey || evento.metaKey || evento.shiftKey || evento.altKey) return;

        evento.preventDefault();
        enlaceActivo = enlace;
        error.hidden = true;
        imagen.alt = enlace.querySelector("img").alt;
        imagen.hidden = false;
        imagen.src = enlace.href;
        visorFoto.showModal();
    });

    imagen.addEventListener("error", () => {
        if (!visorFoto.open) return;
        imagen.hidden = true;
        error.hidden = false;
    });

    visorFoto.addEventListener("close", () => {
        imagen.hidden = true;
        imagen.removeAttribute("src");
        enlaceActivo?.focus({ preventScroll: true });
    });
}
