"""Rebuilds the duck animations: python assets/mascot/build.py

duck.py holds the drawings (one function per pose), kit.py turns them into Lottie files.
"""
import os

from duck import ALL
from kit import lottie

OUT = os.path.join(os.path.dirname(__file__), '..', '..', 'app', 'src', 'main', 'res', 'raw')

for name, scene in ALL.items():
    width, height, frames, layers, _, _ = scene()
    with open(os.path.join(OUT, f'{name}.json'), 'w', encoding='utf8', newline='') as f:
        f.write(lottie(width, height, frames, layers))
