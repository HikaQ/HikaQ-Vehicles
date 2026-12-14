"""Sparse factorisation worker for Blender's constrained skin fairing.

Runs with the asset toolchain's Python (NumPy/SciPy); Blender's embedded Python
need not have binary SciPy modules matching its own Python version.
"""
import sys
import numpy as np
from scipy.sparse import coo_matrix, eye
from scipy.sparse.linalg import splu


def solve(path):
    with np.load(path) as data:
        rows, columns, values = data['rows'], data['columns'], data['values']
        shape = tuple(data['shape'])
        rhs, tether = data['rhs'], float(data['tether'])
    lap = coo_matrix((values, (rows, columns)), shape=shape).tocsc()
    system = (lap.T @ lap + tether * eye(shape[1], format='csc')).tocsc()
    delta = splu(system).solve(rhs)
    residual = float(np.linalg.norm(system @ delta-rhs) / max(1e-12, np.linalg.norm(rhs)))
    assert residual < 1e-7 and np.isfinite(delta).all(), f'Skin fairing did not converge: {residual}'
    np.savez(path, delta=delta, residual=residual)
    print('DIRECT FAIR SOLVE:', shape, 'residual', residual)


if __name__ == '__main__':
    solve(sys.argv[1])
