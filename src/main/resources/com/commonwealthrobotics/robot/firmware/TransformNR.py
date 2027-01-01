"""Rigid homogeneous transforms; no Euler convention inference."""
import math


class TransformNR:
    def __init__(self, x=0, y=0, z=0, matrix=None):
        self.matrix = matrix if matrix is not None else [[1, 0, 0, x], [0, 1, 0, y], [0, 0, 1, z], [0, 0, 0, 1]]

    def times(self, other):
        a, b = self.matrix, other.matrix
        return TransformNR(matrix=[[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)])

    def inverse(self):
        m = self.matrix
        r = [[m[j][i] for j in range(3)] for i in range(3)]
        return TransformNR(matrix=[r[i] + [-sum(r[i][j] * m[j][3] for j in range(3))] for i in range(3)] + [[0, 0, 0, 1]])

    def getX(self):
        return self.matrix[0][3]

    def getY(self):
        return self.matrix[1][3]

    def getZ(self):
        return self.matrix[2][3]
