(function () {
  "use strict";

  var root = document.documentElement;
  var themeToggle = document.getElementById("themeToggle");
  var printButton = document.getElementById("printButton");
  var progress = document.getElementById("progress");

  function setTheme(theme) {
    root.dataset.theme = theme;
    try {
      localStorage.setItem("nexsys-docs-theme", theme);
    } catch (error) {
      // El documento funciona igual si el navegador bloquea localStorage.
    }
    if (themeToggle) {
      var isDark = theme === "dark";
      themeToggle.textContent = isDark ? "Tema claro" : "Tema oscuro";
      themeToggle.setAttribute("aria-label", isDark ? "Cambiar a tema claro" : "Cambiar a tema oscuro");
    }
  }

  if (themeToggle) {
    themeToggle.addEventListener("click", function () {
      setTheme(root.dataset.theme === "dark" ? "light" : "dark");
    });
    setTheme(root.dataset.theme || "light");
  }

  if (printButton) {
    printButton.addEventListener("click", function () {
      window.print();
    });
  }

  function updateProgress() {
    if (!progress) return;
    var scrollTop = window.scrollY || document.documentElement.scrollTop;
    var docHeight = document.documentElement.scrollHeight - window.innerHeight;
    var ratio = docHeight > 0 ? Math.min(1, Math.max(0, scrollTop / docHeight)) : 0;
    progress.style.width = (ratio * 100).toFixed(2) + "%";
  }

  window.addEventListener("scroll", updateProgress, { passive: true });
  window.addEventListener("resize", updateProgress);
  updateProgress();

  var tocLinks = Array.prototype.slice.call(
    document.querySelectorAll('.toc a[href^="#"]')
  );
  var linksById = {};
  tocLinks.forEach(function (link) {
    linksById[link.getAttribute("href").slice(1)] = link;
  });

  function activate(id) {
    tocLinks.forEach(function (link) {
      link.classList.remove("active");
    });
    var activeLink = linksById[id];
    if (activeLink) {
      activeLink.classList.add("active");
    }
  }

  var headings = Array.prototype.slice.call(
    document.querySelectorAll(".doc h2[id], .doc h3[id]")
  );

  if ("IntersectionObserver" in window && headings.length) {
    var visible = new Map();
    var observer = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (entry.isIntersecting) {
            visible.set(entry.target.id, entry.boundingClientRect.top);
          } else {
            visible.delete(entry.target.id);
          }
        });

        if (!visible.size) return;

        var firstId = Array.from(visible.entries())
          .sort(function (a, b) {
            return a[1] - b[1];
          })[0][0];

        activate(firstId);
      },
      {
        rootMargin: "-96px 0px -68% 0px",
        threshold: 0
      }
    );

    headings.forEach(function (heading) {
      observer.observe(heading);
    });
  }

  var mobileToc = document.querySelector(".mobile-toc");
  if (mobileToc) {
    mobileToc.addEventListener("click", function (event) {
      if (event.target.closest("a")) {
        mobileToc.removeAttribute("open");
      }
    });
  }
})();
